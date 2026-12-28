package scalafiddle.compiler

import java.io._
import java.nio.channels.{FileLock, OverlappingFileLockException}
import java.nio.file.Paths

import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.stream.ActorMaterializer
import org.apache.maven.artifact.versioning.ComparableVersion
import org.scalajs.core.tools.io.{RelativeVirtualFile, _}
import org.slf4j.LoggerFactory

import scala.concurrent.duration._
import scala.tools.nsc.io.AbstractFile
import scalafiddle.compiler.cache._
import scalafiddle.shared.ExtLib

class JarEntryIRFile(outerPath: String, val relativePath: String)
    extends MemVirtualSerializedScalaJSIRFile(s"$outerPath:$relativePath")
    with RelativeVirtualFile

class VirtualFlatJarFile(flatJar: FlatJar, ffs: FlatFileSystem) extends VirtualJarFile {
  override def content: Array[Byte] = null
  override def path: String         = flatJar.name
  override def exists: Boolean      = true

  override def sjsirFiles: Seq[VirtualScalaJSIRFile with RelativeVirtualFile] = {
    flatJar.files.filter(_.path.endsWith("sjsir")).map { file =>
      val content = ffs.load(flatJar, file.path)
      new JarEntryIRFile(flatJar.name, file.path).withContent(content).withVersion(Some(path))
    }
  }
}

/**
  * Loads the jars that make up the classpath of the scala-js-fiddle
  * compiler and re-shapes it into the correct structure to satisfy
  * scala-compile and scalajs-tools
  */
class LibraryManager(val depLibs: Seq[ExtLib]) {
  implicit val system       = ActorSystem()
  implicit val materializer = ActorMaterializer()
  implicit val ec           = system.dispatcher

  val log     = LoggerFactory.getLogger(getClass)
  val timeout = 60.seconds

  val baseLibs = Seq(
    s"/scala-library-${Config.scalaVersion}.jar",
    s"/scala-reflect-${Config.scalaVersion}.jar",
    s"/scalajs-library_${Config.scalaMainVersion}-${Config.scalaJSVersion}.jar",
    s"/page_sjs${Config.scalaJSMainVersion}_${Config.scalaMainVersion}-${Config.version}.jar"
  )

  val sjsVersion = s"_sjs${Config.scalaJSMainVersion}_${Config.scalaMainVersion}"

  val commonJars = {
    log.debug("Loading common libraries...")
    val jarFiles = baseLibs.map { name =>
      val stream = getClass.getResourceAsStream(name)
      log.debug(s"Loading resource $name")
      if (stream == null) {
        throw new Exception(s"Classpath loading failed, jar $name not found")
      }
      name -> stream
    }.seq

    val bootFiles = for {
      prop <- Seq("sun.boot.class.path")
      path <- System.getProperty(prop).split(System.getProperty("path.separator"))
      vfile = scala.reflect.io.File(path)
      if vfile.exists && !vfile.isDirectory
    } yield {
      val name = "system/" + path.split(File.separatorChar).last
      log.debug(s"Loading resource $name")
      name -> vfile.inputStream()
    }
    log.debug("Common libraries loaded...")
    jarFiles ++ bootFiles
  }

  import coursier.{Dependency, Fetch, LocalRepositories, Module, ModuleName, Organization, Repositories}

  private def toDependency(lib: ExtLib): Dependency = {
    val exclusions = Set(
      (Organization("org.scala-lang"), ModuleName("scala-reflect")),
      (Organization("org.scala-lang"), ModuleName("scala-library")),
      (Organization("org.scala-js"), ModuleName(s"scalajs-library_${Config.scalaMainVersion}")),
      (Organization("org.scala-js"), ModuleName(s"scalajs-test-interface_${Config.scalaMainVersion}"))
    )
    val artifact =
      if (lib.compileTimeOnly) s"${lib.artifact}_${Config.scalaMainVersion}" else lib.artifact + sjsVersion
    Dependency(Module(Organization(lib.group), ModuleName(artifact)), lib.version).withExclusions(exclusions)
  }

  /** A resolved jar, without the exclusions etc of the Dependency it came from */
  case class ResolvedLib(module: Module, version: String)

  def loadCoursier(libs: Seq[ExtLib]) = {
    log.debug(s"Loading: $libs")

    // resolve each library separately, conflicts between libraries are handled in resolveDeps
    val results: Seq[(ExtLib, Seq[(ResolvedLib, File)])] = libs.map { lib =>
      val result = Fetch()
        .withRepositories(Seq(LocalRepositories.ivy2Local, Repositories.central))
        .addDependencies(toDependency(lib))
        .runResult()
      val jars = result.detailedArtifacts.collect {
        case (dep, _, _, file) if file.getName.endsWith(".jar") => (ResolvedLib(dep.module, dep.version), file)
      }
      log.debug(s"Deps for $lib: ${jars.size}")
      lib -> jars
    }

    val jars = results.flatMap(_._2).distinct.map { case (dep, file) => (dep, file.toString, new FileInputStream(file)) }

    // acquire an exclusive lock to prevent others from updating the FFS at the same time
    Paths.get(Config.libCache).toFile.mkdirs()
    val lockFile       = Paths.get(Config.libCache).resolve("ffs.lck").toFile
    val lockChannel    = new RandomAccessFile(lockFile, "rw").getChannel
    var lock: FileLock = null
    try {
      while (lock == null) {
        try {
          lock = lockChannel.tryLock()
        } catch {
          case e: OverlappingFileLockException =>
            lock = null
        }
        if (lock == null) {
          print("\rAcquiring lock...")
          Thread.sleep(1000)
        }
      }

      val ffs    = FlatFileSystem.build(Paths.get(Config.libCache), jars.map(j => (j._2, j._3)) ++ commonJars)
      val absffs = new AbstractFlatFileSystem(ffs)

      val jarFlatFiles       = jars.map(jar => (jar._1, absffs.roots(jar._2)))
      val commonJarFlatFiles = commonJars.map(jar => (jar._1, absffs.roots(jar._1))).toMap

      val commonLibs = commonJars.map { case (jar, _) => jar -> commonJarFlatFiles(jar) }
      val extLibMap = results.map {
        case (lib, deps) =>
          (lib, deps.flatMap { case (dep, _) => jarFlatFiles.find(_._1 == dep) }.distinct)
      }.toMap

      (commonLibs, extLibMap, ffs)
    } finally {
      lock.release()
      lockChannel.close()
    }
  }

  def resolveDeps(deps: Seq[ResolvedLib]): Seq[ResolvedLib] = {
    deps
      .groupBy(_.module)
      .map {
        case (_, versions) =>
          // sort by version, select latest
          versions.maxBy(lib => new ComparableVersion(lib.version))
      }
      .toSeq
  }

  /**
    * External libraries loaded from repository
    */
  log.debug("Loading external libraries")
  val (commonLibs, extLibraries, ffs) = loadCoursier(depLibs)

  val flatDeps = extLibraries.flatMap(_._2).groupBy(_._1).mapValues(_.head._2)

  /**
    * The loaded files shaped for Scala-Js-Tools to use
    */
  def lib4linker(file: AbstractFlatJar) = {
    val jarFile = new VirtualFlatJarFile(file.flatJar, ffs)
    IRFileCache.IRContainer.Jar(jarFile)
  }

  /**
    * In memory cache of all the jars used in the compiler. This takes up some
    * memory but is better than reaching all over the filesystem every time we
    * want to do something.
    */
  val commonLibraries4compiler = commonLibs.map { case (name, data) => data.root }.seq
  val dependency4compiler      = flatDeps.map { case (dep, data)    => dep -> data.root }.seq

  /**
    * In memory cache of all the jars used in the linker.
    */
  val commonLibraries4linker = commonLibs.map { case (name, file) => lib4linker(file) }
  val dependency4linker      = flatDeps.map { case (dep, file)    => dep -> lib4linker(file) }

  def deps(extLibs: Set[ExtLib]) = {
    val resolved = resolveDeps(extLibs.flatMap(lib => extLibraries(lib).map(_._1)).toList)
    // log.debug(s"Resolved libraries: ${resolved.map(_.moduleVersion)}")
    resolved
  }

  def compilerLibraries(extLibs: Set[ExtLib]): Seq[AbstractFile] = {
    commonLibraries4compiler ++ deps(extLibs).map(dep => dependency4compiler(dep))
  }

  val irCache      = new IRFileCache
  val linkerCaches = new LRUCache[Seq[IRFileCache.VirtualRelativeIRFile]]("IRFiles")

  def linkerLibraries(extLibs: Set[ExtLib]) = {
    this.synchronized {
      linkerCaches.getOrUpdate(extLibs, {
        val loadedJars = commonLibraries4linker ++ deps(extLibs).map(dep => dependency4linker(dep))
        val cache      = irCache.newCache
        cache.cached(loadedJars)
      })
    }
  }
}
