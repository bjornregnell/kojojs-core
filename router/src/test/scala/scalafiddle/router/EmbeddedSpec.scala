package scalafiddle.router

import org.apache.pekko.http.scaladsl.model.headers.{Host, HttpOrigin}
import org.scalatest.{FlatSpec, Matchers}

class EmbeddedSpec extends FlatSpec with Matchers {
  "The router" should "let its own pages compile, with the port they are on, and no others" in {
    val own = WebService.ownOrigins(Some(Host("ikojo.in", 8880)))
    own should contain(HttpOrigin("http://ikojo.in:8880"))
    own should contain(HttpOrigin("https://ikojo.in:8880"))
    own should not contain HttpOrigin("http://ikojo.in:9999")
    own should not contain HttpOrigin("http://example.org")
    WebService.ownOrigins(None) shouldBe empty
  }

  "The code frame" should "not share origin with other pages, nor open windows that do" in {
    val policy = WebService.codeFramePolicy.value
    policy should startWith("sandbox ")
    policy should not include "allow-same-origin"
    policy should not include "escape-sandbox"
  }
}
