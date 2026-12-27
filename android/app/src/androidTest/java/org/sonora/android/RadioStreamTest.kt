package org.sonora.android

import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlinx.coroutines.*
import org.junit.Test

class RadioStreamTest {
    @Test fun followsLocalHttpStationPlaylists() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val silence = ByteBuffer.allocate(44 + 64000).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(64036).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(64000).array()
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val host = "http://127.0.0.1:${server.localPort}"
            val worker = thread(isDaemon = true) {
                repeat(3) {
                    val connection = runCatching { server.accept() }.getOrNull() ?: return@thread
                    connection.use {
                        val input = it.getInputStream().bufferedReader()
                        val path = input.readLine().split(" ")[1]
                        while (!input.readLine().isNullOrEmpty()) Unit
                        val body = when (path) {
                            "/radio.pls" -> "[playlist]\nFile1=$host/list.m3u\n".toByteArray()
                            "/list.m3u" -> "#EXTM3U\n$host/audio\n".toByteArray()
                            else -> silence
                        }
                        it.getOutputStream().apply {
                            write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            write(body)
                            flush()
                        }
                    }
                }
            }
            runBlocking(Dispatchers.Main) {
                val sources = RadioSources()
                val player = ExoPlayer.Builder(context).build()
                try {
                    player.setMediaSource(sources.source(RadioStation(name = "Test", address = "$host/radio.pls")))
                    player.prepare()
                    player.play()
                    withTimeout(10000) {
                        while (!player.isPlaying) {
                            player.playerError?.let { throw it }
                            delay(50)
                        }
                    }
                } finally {
                    player.release()
                    sources.close()
                }
            }
            worker.join(1000)
        }
    }
}
