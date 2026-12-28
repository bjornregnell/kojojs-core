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
    val pekko         = "1.7.1"
    val pekkoHttp     = "1.5.0"
    val upickle       = "0.4.4"
    val ace           = "1.2.2"
    val dom           = "0.9.8"
    val scalatags     = "0.6.7"
    val async         = "0.9.7"
    val coursier      = "2.1.24"
    val jsoup         = "1.24.1"
    val base64        = "0.2.4"
    // the version that scalajs-tools depends on
    val closure       = "v20190513"
  }

  val pekko = Seq(
    "org.apache.pekko" %% "pekko-actor"  % versions.pekko,
    "org.apache.pekko" %% "pekko-stream" % versions.pekko,
    "org.apache.pekko" %% "pekko-slf4j"  % versions.pekko,
    "org.apache.pekko" %% "pekko-http"   % versions.pekkoHttp
  )

  val logging = Seq(
    "net.logstash.logback" % "logstash-logback-encoder" % "5.0",
    "ch.qos.logback"       % "logback-classic"          % "1.3.16"
  )

  /** Fixed versions of vulnerable transitive dependencies */
  val securityOverrides = Set(
    "ch.qos.logback"             % "logback-core"        % "1.3.16",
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
