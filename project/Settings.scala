import sbt._

/**
  * Application settings. Configure the build for your application here.
  * You normally don't have to touch the actual build definition after this.
  */
object Settings {

  /** Options for the scala compiler */
  val scalacArgs = Seq(
    "-Xlint",
    "-unchecked",
    "-deprecation",
    "-feature"
  )

  /** Declare global dependency versions here to avoid mismatches in multi part dependencies */
  object versions {
    val fiddle        = "1.1.1"
    val scalatest     = "3.0.3"
    val macroParadise = "2.1.0"
    val kindProjector = "0.9.6"
    val akka          = "2.5.32"
    val akkaHttp      = "10.1.15"
    val upickle       = "0.4.4"
    val ace           = "1.2.2"
    val dom           = "0.9.8"
    val scalatags     = "0.6.7"
    val async         = "0.9.7"
    val coursier      = "2.1.24"
    val jsoup         = "1.24.1"
    val kamon         = "0.6.7"
    val base64        = "0.2.4"
    // the version that scalajs-tools depends on
    val closure       = "v20190513"
  }

  val kamon = Seq(
    "io.kamon" %% "kamon-core"   % versions.kamon,
    "io.kamon" %% "kamon-statsd" % versions.kamon
  )

  val akka = Seq(
    "com.typesafe.akka" %% "akka-actor"  % versions.akka,
    "com.typesafe.akka" %% "akka-stream" % versions.akka,
    "com.typesafe.akka" %% "akka-slf4j"  % versions.akka,
    "com.typesafe.akka" %% "akka-http"   % versions.akkaHttp
  )

  val logging = Seq(
    "net.logstash.logback" % "logstash-logback-encoder" % "5.0",
    "ch.qos.logback"       % "logback-classic"          % "1.2.13"
  )

  /** Fixed versions of vulnerable transitive dependencies */
  val securityOverrides = Set(
    "ch.qos.logback"             % "logback-core"        % "1.2.13",
    "com.fasterxml.jackson.core" % "jackson-annotations" % "2.18.13",
    "com.fasterxml.jackson.core" % "jackson-core"        % "2.18.13",
    "com.fasterxml.jackson.core" % "jackson-databind"    % "2.18.13",
    "com.google.code.gson"       % "gson"                % "2.8.9",
    "com.google.guava"           % "guava"               % "33.7.2-jre",
    "com.google.protobuf"        % "protobuf-java"       % "3.25.9",
    "org.apache.commons"         % "commons-lang3"       % "3.18.0",
    "org.codehaus.plexus"        % "plexus-utils"        % "3.6.1"
  )
}
