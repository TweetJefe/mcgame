package org.mobachess.session.account

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Сердцебиение продолжается и при свёрнутом окне, когда кадры могут не отрисовываться. */
class PresenceHeartbeat(private val account: AccountSession) : AutoCloseable {
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "mobachess-presence").apply { isDaemon = true }
    }
    private val activity = PresenceActivity(System.nanoTime())
    private var lastX: Int? = null
    private var lastY: Int? = null
    private var lastSession: String? = null
    private var lastStatus: String? = null
    private var nextSend = 0L
    private var busy = false

    init { worker.scheduleWithFixedDelay(::tick, 0, 1, TimeUnit.SECONDS) }

    fun update() {
        val x = Gdx.input.x
        val y = Gdx.input.y
        if (x != lastX || y != lastY || Gdx.input.isTouched || Gdx.input.isKeyJustPressed(Input.Keys.ANY_KEY)) {
            activity.interact(System.nanoTime())
        }
        lastX = x
        lastY = y
    }

    fun pause() = activity.pause()
    fun resume() = activity.resume(System.nanoTime())

    @Synchronized
    private fun tick() {
        val session = account.identity?.sessionId
        if (session == null) {
            lastSession = null
            return
        }
        if (busy) return
        val now = System.nanoTime()
        val status = activity.status(now)
        if (session == lastSession && status == lastStatus && now - nextSend < 0) return
        lastSession = session
        lastStatus = status
        nextSend = now + TimeUnit.SECONDS.toNanos(20)
        busy = true
        account.presence(status).whenComplete { _, failure ->
            synchronized(this) {
                busy = false
                if (failure != null) nextSend = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            }
        }
    }

    override fun close() { worker.shutdownNow() }
}

internal class PresenceActivity(private var lastInput: Long) {
    private var paused = false
    @Synchronized fun interact(now: Long) { if (!paused) lastInput = now }
    @Synchronized fun pause() { paused = true }
    @Synchronized fun resume(now: Long) { paused = false; lastInput = now }
    @Synchronized fun status(now: Long): String =
        if (paused || now - lastInput >= TimeUnit.MINUTES.toNanos(5)) "away" else "online"
}
