package com.andrerinas.openheadunit.aap

import com.andrerinas.openheadunit.lyrics.LyricsSearch
import com.andrerinas.openheadunit.lyrics.NowPlaying
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket

/** Over a real local connection, with this test as the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PhoneLinkTest {
    @Test fun `a link lost during a question fails it at once and comes back by itself`() = runBlocking {
        val here = InetAddress.getByName("127.0.0.1")
        ServerSocket(PhoneLink.PORT, 2, here).use { phone ->
            val link = launch(Dispatchers.IO) { PhoneLink.run { PhoneLink.Route(here, null) } }
            withTimeout(30_000) {
                val first = async(Dispatchers.IO) { phone.accept() }.await()
                first.getOutputStream().write("{\"battery\":54}\n".toByteArray())
                PhoneLink.connected.first { it }
                val asked = System.nanoTime()
                val question = async(Dispatchers.IO) { try { PhoneLink.fetch("https://lrclib.net/a") } catch (e: IOException) { e } }
                async(Dispatchers.IO) { first.getInputStream().bufferedReader().readLine() }.await()
                first.close()
                assertTrue(question.await() is IOException)
                assertTrue((System.nanoTime() - asked) / 1_000_000 < 5_000)
                PhoneLink.connected.first { !it }
                assertThrows(IOException::class.java) { PhoneLink.fetch("https://lrclib.net/a") }

                val second = async(Dispatchers.IO) { phone.accept() }.await()
                second.getOutputStream().write("{\"battery\":53}\n".toByteArray())
                PhoneLink.connected.first { it }
                val answer = async(Dispatchers.IO) { PhoneLink.fetch("https://lrclib.net/b") }
                val request = JSONObject(async(Dispatchers.IO) { second.getInputStream().bufferedReader().readLine() }.await())
                second.getOutputStream().write((JSONObject().put("id", request.getInt("id")).put("status", 200).put("body", "歌词").toString() + "\n").toByteArray())
                assertEquals("歌词", answer.await())

                val out = second.getOutputStream(); val lines = second.getInputStream().bufferedReader()
                suspend fun search(reply: JSONObject): Any? {
                    val words = async(Dispatchers.IO) { try { PhoneLink.search(NowPlaying.Track("晴天", "周杰倫", 269), true) } catch (e: IOException) { e } }
                    val asked = JSONObject(async(Dispatchers.IO) { lines.readLine() }.await())
                    assertEquals("now", asked.getString("search")); assertEquals(269, asked.getInt("seconds"))
                    out.write((reply.put("id", asked.getInt("id")).toString() + "\n").toByteArray())
                    return words.await()
                }
                assertEquals("歌词", search(JSONObject().put("found", true).put("words", "歌词")))
                assertNull(search(JSONObject().put("found", false)))
                assertTrue(search(JSONObject().put("error", "x").put("unsure", true)) is LyricsSearch.Unsure)
                assertTrue(search(JSONObject().put("duration", 1.0)) is PhoneLink.TooOld)
                second.close()
            }
            link.cancel()
        }
    }
}
