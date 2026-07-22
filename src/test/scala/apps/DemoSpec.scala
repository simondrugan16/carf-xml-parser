package apps

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class DemoSpec extends AnyFlatSpec with Matchers {

  "Demo.main" should "run against the demo files without throwing" in {
    noException should be thrownBy Demo.main(Array.empty)
  }
}
