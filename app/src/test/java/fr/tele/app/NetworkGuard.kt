package fr.tele.app

object NetworkGuard {
    fun stray(address: String) {
        throw AssertionError("unexpected request: $address")
    }
}
