import sbt._
import Keys._
import Settings._

scalafmtOnCompile in ThisBuild := false
scalafmtVersion in ThisBuild := "1.3.0"

val commonSettings = Seq(
  scalacOptions := scalacArgs,
  scalaVersion := "2.12.10",
  version := versions.fiddle,
  dependencyOverrides ++= securityOverrides,
  libraryDependencies ++= Seq(
    )
)

lazy val root = project
  .in(file("."))
  .aggregate(page, compilerServer, runtime, client, router)

lazy val shared = project
  .enablePlugins(ScalaJSPlugin)
  .settings(commonSettings)

lazy val client = project
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(shared)
  .settings(commonSettings)
  .settings(
    libraryDependencies ++= Seq(
      "org.scala-js"           %%% "scalajs-dom" % versions.dom,
      "com.github.marklister"  %%% "base64"      % versions.base64,
      "org.scala-lang.modules" %% "scala-async"  % versions.async % "provided"
    ),
    //scalaJSLinkerConfig in (Compile, fullOptJS) ~= { _.withClosureCompilerIfAvailable(false) },
    // rename output always to -opt.js
    artifactPath in (Compile, fastOptJS) := ((crossTarget in (Compile, fastOptJS)).value /
      ((moduleName in fastOptJS).value + "-opt.js")),
    relativeSourceMaps := true
  )

lazy val page = project
  .enablePlugins(ScalaJSPlugin)
  .settings(commonSettings)
  .settings(
    libraryDependencies ++= Seq(
      "org.scala-js" %%% "scalajs-dom" % versions.dom,
      "com.lihaoyi"  %%% "scalatags"   % versions.scalatags
    )
  )

lazy val runtime = project
  .settings(commonSettings)
  .settings(
    libraryDependencies ++= Seq(
      "org.scala-js"   %% "scalajs-library" % scalaJSVersion,
      "org.scala-lang" % "scala-reflect"    % scalaVersion.value
    )
  )

lazy val compilerServer = project
  .in(file("compiler-server"))
  .dependsOn(shared, page)
  .enablePlugins(JavaAppPackaging)
  .enablePlugins(sbtdocker.DockerPlugin)
  .settings(commonSettings)
  .settings(Revolver.settings: _*)
  .settings(
    name := "scalafiddle-core",
    crossScalaVersions := Seq("2.11.12", "2.12.4"),
    libraryDependencies ++= Seq(
      "org.scala-lang"         % "scala-compiler"   % scalaVersion.value,
      "org.scala-js"           % "scalajs-compiler" % scalaJSVersion cross CrossVersion.full,
      "org.scala-js"           %% "scalajs-tools"   % scalaJSVersion,
      "org.scalamacros"        %% "paradise"        % versions.macroParadise cross CrossVersion.full,
      "org.spire-math"         %% "kind-projector"  % versions.kindProjector cross CrossVersion.binary,
      "org.scala-lang.modules" %% "scala-async"     % versions.async % "provided",
      "com.lihaoyi"            %% "scalatags"       % versions.scalatags,
      "com.lihaoyi"            %% "upickle"         % versions.upickle,
      // the plain closure-compiler jar has old copies of guava, protobuf and gson inside
      "com.google.javascript"  % "closure-compiler-unshaded" % versions.closure,
      "io.get-coursier"        %% "coursier"        % versions.coursier,
      "org.jsoup"              % "jsoup"            % versions.jsoup,
      "org.apache.maven"       % "maven-artifact"   % "3.3.9",
      "org.xerial.snappy"      % "snappy-java"      % "1.1.10.9",
      "org.xerial.larray"      %% "larray"          % "0.4.0"
    ) ++ kamon ++ akka ++ logging,
    excludeDependencies ++= Seq(
      SbtExclusionRule("com.google.javascript", "closure-compiler"),
      // only for unpacking archives with coursier, which isn't done here
      SbtExclusionRule("io.airlift", "aircompressor")
    ),
    // the compiler has code inlined from exactly this version of the library, coursier asks for a newer one
    dependencyOverrides ++= Set(
      "org.scala-lang" % "scala-library" % scalaVersion.value,
      "org.scala-lang" % "scala-reflect" % scalaVersion.value
    ),
    (resources in Compile) ++= {
      (managedClasspath in (runtime, Compile)).value.map(_.data) ++ Seq(
        (packageBin in (page, Compile)).value
      )
    },
    resolvers += "Typesafe Repo" at "http://repo.typesafe.com/typesafe/releases/",
    javaOptions in reStart ++= Seq("-Xmx3g", "-Xss4m"),
    javaOptions in Universal ++= Seq("-J-Xss4m"),
    resourceGenerators in Compile += Def.task {
      // store build version in a property file
      val file = (resourceManaged in Compile).value / "version.properties"
      val contents =
        s"""
           |version=${version.value}
           |scalaVersion=${scalaVersion.value}
           |scalaJSVersion=$scalaJSVersion
           |aceVersion=${versions.ace}
           |""".stripMargin
      IO.write(file, contents)
      Seq(file)
    }.taskValue,
    scriptClasspath := Seq("../config/") ++ scriptClasspath.value,
    // coursier has an old copy of jsoup inside, used only by the class that we replace with one that uses the jsoup above
    scriptClasspathOrdering := scriptClasspathOrdering.value.map {
      case (jar, path) if jar.getName.startsWith("coursier-util_") =>
        val stripped = path.stripSuffix(".jar") + "-stripped.jar"
        StripJar(
          jar,
          Seq("coursier/util/WebPageCompatibility.class", "coursier/util/shaded/org/jsoup/", "META-INF/maven/org.jsoup/", "META-INF/versions/9/"),
          "org/jsoup",
          target.value / "stripped" / file(stripped).getName
        ) -> stripped
      case other => other
    },
    dockerfile in docker := {
      val appDir: File = stage.value
      val targetDir    = "/app"

      new Dockerfile {
        from("anapsix/alpine-java:8_jdk")
        run("apk", "add", "--update", "bash", "libc6-compat")
        entryPoint(s"$targetDir/bin/${executableScriptName.value}")
        copy(appDir, targetDir)
      }
    },
    imageNames in docker := Seq(
      ImageName(
        namespace = Some("scalafiddle"),
        repository = s"scalafiddle-core-${scalaBinaryVersion.value}",
        tag = Some("latest")
      ),
      ImageName(
        namespace = Some("scalafiddle"),
        repository = s"scalafiddle-core-${scalaBinaryVersion.value}",
        tag = Some(version.value)
      )
    )
  )

lazy val router = (project in file("router"))
  .enablePlugins(JavaAppPackaging)
  .enablePlugins(sbtdocker.DockerPlugin)
  .dependsOn(shared)
  .settings(Revolver.settings: _*)
  .settings(commonSettings)
  .settings(
    name := "scalafiddle-router",
    libraryDependencies ++= Seq(
      "com.lihaoyi"           %% "scalatags"      % versions.scalatags,
      "org.webjars"           % "ace"             % versions.ace,
      "org.webjars"           % "normalize.css"   % "2.1.3",
      "org.webjars"           % "jquery"          % "2.2.2",
      "org.webjars.npm"       % "js-sha1"         % "0.4.0",
      "com.lihaoyi"           %% "upickle"        % versions.upickle,
      "com.github.marklister" %% "base64"         % versions.base64,
      "ch.megard"             %% "akka-http-cors" % "0.3.0",
      "com.typesafe.akka"     %% "akka-testkit"   % versions.akka % "test",
      "org.scalatest"         %% "scalatest"      % versions.scalatest % "test"
    ) ++ kamon ++ akka ++ logging,
    javaOptions in reStart ++= Seq("-Xmx1g"),
    scriptClasspath := Seq("../config/") ++ scriptClasspath.value,
    resourceGenerators in Compile += Def.task {
      // store build version in a property file
      val file = (resourceManaged in Compile).value / "version.properties"
      val contents =
        s"""
           |version=${version.value}
           |scalaVersion=${scalaVersion.value}
           |scalaJSVersion=$scalaJSVersion
           |aceVersion=${versions.ace}
           |""".stripMargin
      IO.write(file, contents)
      Seq(file)
    }.taskValue,
    (resources in Compile) ++= {
      // Seq((fullOptJS in (client, Compile)).value.data)
      Seq((fastOptJS in (client, Compile)).value.data)
    },
    dockerfile in docker := {
      val appDir: File = stage.value
      val targetDir    = "/app"

      new Dockerfile {
        from("anapsix/alpine-java:8_jdk")
        run("apk", "add", "--update", "bash", "libc6-compat")
        entryPoint(s"$targetDir/bin/${executableScriptName.value}")
        copy(appDir, targetDir)
        expose(8880)
      }
    },
    imageNames in docker := Seq(
      ImageName(
        namespace = Some("scalafiddle"),
        repository = "scalafiddle-router",
        tag = Some("latest")
      ),
      ImageName(
        namespace = Some("scalafiddle"),
        repository = "scalafiddle-router",
        tag = Some(version.value)
      )
    )
  )
