
package com.setkacup.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import okhttp3.*
import org.json.JSONArray
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : Activity() {

    private val client = OkHttpClient()
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.rgb(245, 247, 250))

        val header = TextView(this)
        header.text = "SETKA CUP"
        header.textSize = 25f
        header.setTextColor(Color.WHITE)
        header.gravity = Gravity.CENTER
        header.setPadding(16, 22, 16, 22)
        header.setBackgroundColor(Color.rgb(20, 40, 75))
        root.addView(header)

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL

        val scheduleButton = Button(this)
        scheduleButton.text = "РАСПИСАНИЕ"

        val liveButton = Button(this)
        liveButton.text = "LIVE"

        tabs.addView(scheduleButton, LinearLayout.LayoutParams(0, 55, 1f))
        tabs.addView(liveButton, LinearLayout.LayoutParams(0, 55, 1f))
        root.addView(tabs)

        val scroll = ScrollView(this)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(12, 12, 12, 20)
        scroll.addView(content)

        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)

        scheduleButton.setOnClickListener {
            loadSchedule()
        }

        liveButton.setOnClickListener {
            showLive()
        }

        loadSchedule()
    }

    private fun loadSchedule() {
        content.removeAllViews()
        addText("Загрузка расписания...", 18f)

        val request = Request.Builder()
            .url("https://tabletennis.setkacup.com/api/Matches/nearest/ru")
            .build()

        client.newCall(request).enqueue(object : Callback {

            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    content.removeAllViews()
                    addText("Ошибка соединения: ${e.message}", 16f)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                val successful = response.isSuccessful

                runOnUiThread {
                    content.removeAllViews()

                    if (!successful) {
                        addText("Ошибка сервера: ${response.code}", 16f)
                        return@runOnUiThread
                    }

                    try {
                        val matches = JSONArray(body)
                        var shown = 0

                        addText("БЛИЖАЙШИЕ МАТЧИ", 21f)

                        for (i in 0 until matches.length()) {
                            val match = matches.getJSONObject(i)

                            val male1 = match.optBoolean("player1Gender", false)
                            val male2 = match.optBoolean("player2Gender", false)

                            if (!male1 || !male2) continue

                            val name1 =
                                match.optString("player1FirstName") + " " +
                                match.optString("player1LastName")

                            val name2 =
                                match.optString("player2FirstName") + " " +
                                match.optString("player2LastName")

                            val time = formatTime(
                                match.optString("startDate")
                            )

                            addMatch(name1, name2, time)
                            shown++
                        }

                        if (shown == 0) {
                            addText("Подходящих матчей пока нет.", 16f)
                        }

                    } catch (e: Exception) {
                        addText("Ошибка обработки данных: ${e.message}", 15f)
                    }
                }
            }
        })
    }

    private fun formatTime(value: String): String {
        return try {
            val input = SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                Locale.US
            )
            input.timeZone = TimeZone.getTimeZone("UTC")

            val date = input.parse(value) ?: return value

            val output = SimpleDateFormat("HH:mm", Locale.getDefault())
            output.timeZone = TimeZone.getDefault()
            output.format(date)
        } catch (e: Exception) {
            value
        }
    }

    private fun addMatch(name1: String, name2: String, time: String) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(14, 12, 14, 12)
        card.setBackgroundColor(Color.WHITE)

        val timeText = TextView(this)
        timeText.text = "Начало: $time"
        timeText.textSize = 13f
        timeText.setTextColor(Color.GRAY)
        card.addView(timeText)

        val players = TextView(this)
        players.text = "$name1\n\n$ name2".replace("$ ", "")
        players.textSize = 17f
        players.setTextColor(Color.rgb(25, 40, 65))
        players.setPadding(0, 8, 0, 4)
        card.addView(players)

        content.addView(card)

        val divider = TextView(this)
        divider.text = ""
        divider.setPadding(0, 3, 0, 3)
        content.addView(divider)
    }

    private fun showLive() {
        content.removeAllViews()
        addText("LIVE МАТЧИ", 21f)
        addText(
            "Подключение LIVE-результатов будет добавлено после проверки API текущих матчей.",
            16f
        )
    }

    private fun addText(value: String, size: Float) {
        val text = TextView(this)
        text.text = value
        text.textSize = size
        text.setTextColor(Color.rgb(30, 40, 55))
        text.setPadding(10, 14, 10, 14)
        content.addView(text)
    }
}
