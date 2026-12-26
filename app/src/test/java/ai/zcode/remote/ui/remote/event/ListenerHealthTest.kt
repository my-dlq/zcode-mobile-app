package ai.zcode.remote.ui.remote.event

import org.junit.Assert.assertEquals
import org.junit.Test

class ListenerHealthTest {
    private val health = ListenerHealth("laptop", 1_000L)
    private fun status(now: Long) = health.snapshot(now, 35_000L).status

    @Test
    fun javascriptAloneDoesNotProveTransportIsOpen() {
        health.heartbeat(10_000)
        assertEquals(ListenerStatus.RETRYING, status(11_000))
        assertEquals(ListenerStatus.INTERRUPTED, status(21_000))
    }

    @Test
    fun onlyCurrentLoginSpaceCanBeGreen() {
        health.connected(2_000)
        val live = health.snapshot(3_000, 35_000)
        assertEquals(ListenerStatus.LISTENING, live.statusFor("laptop"))
        assertEquals(ListenerStatus.IDLE, live.statusFor("laptop:login:1"))
        assertEquals(ListenerStatus.IDLE, live.statusFor("other"))
    }

    @Test
    fun heartbeatExpiresAndResumesEvenWhenWebSocketNeverClosed() {
        health.connected(1_500)
        health.heartbeat(10_000)
        assertEquals(ListenerStatus.LISTENING, status(44_999))
        assertEquals(ListenerStatus.INTERRUPTED, status(45_000))
        health.heartbeat(46_000)
        assertEquals(ListenerStatus.LISTENING, status(46_001))
        assertEquals(ListenerStatus.INTERRUPTED, health.snapshot(46_002, 35_000, offline = true).status)
    }

    @Test
    fun automaticReloadsDoNotKeepExtendingGracePeriod() {
        health.connected(2_000)
        health.heartbeat(11_000)
        health.loading(12_000)
        health.retry(16_000)
        health.loading(17_000)
        health.heartbeat(20_000)
        assertEquals(ListenerStatus.RETRYING, status(31_999))
        assertEquals(ListenerStatus.INTERRUPTED, status(32_000))
        health.retry(33_000, manual = true)
        assertEquals(ListenerStatus.RETRYING, status(33_001))
        health.connected(34_000)
        val recovered = health.snapshot(34_100, 35_000)
        assertEquals(ListenerStatus.LISTENING, recovered.status)
        assertEquals(0, recovered.attempt)
    }

    @Test
    fun failedMonitorCanBeReplacedWithoutLeakingFailure() {
        health.failedToStart()
        assertEquals(ListenerStatus.INTERRUPTED, status(1_100))
        val fresh = health.nextPage(2_000)
        fresh.connected(3_000)
        assertEquals(ListenerStatus.LISTENING, fresh.snapshot(4_000, 35_000).status)
    }

    @Test
    fun replacingHiddenWebViewKeepsLastBeatAndIgnoresLateSignals() {
        health.heartbeat(10_000)
        val replacement = health.nextPage(18_000)
        health.connected(19_000)
        health.heartbeat(20_000)
        val state = replacement.snapshot(22_000, 35_000)
        assertEquals(ListenerStatus.INTERRUPTED, state.status)
        assertEquals(10_000L, state.heartbeatMs)
        assertEquals(1, state.attempt)
        val manual = replacement.nextPage(25_000, manual = true).snapshot(26_000, 35_000)
        assertEquals(ListenerStatus.RETRYING, manual.status)
        assertEquals(1, manual.attempt)
        assertEquals(10_000L, manual.heartbeatMs)
    }
}
