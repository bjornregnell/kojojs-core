package scalafiddle.router

import java.nio.file.Paths

import org.apache.pekko.actor.ActorSystem

import scalafiddle.router.cache.FileCache

object Server extends App {
  // Read the configuration before the actor system starts its threads, so that a bad value stops the program
  Config

  val system = ActorSystem()

  val cache           = new FileCache(Paths.get(Config.cacheDir))
  val compilerManager = system.actorOf(CompilerManager.props, "CompilerManager")

  val webService = new WebService(system, cache, compilerManager)
}
