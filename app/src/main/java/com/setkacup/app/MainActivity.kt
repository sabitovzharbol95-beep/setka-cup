package com.setkacup.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.graphics.Typeface
import okhttp3.*
import org.json.JSONArray
import java.io.IOException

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
        header.setTypeface(null, Typeface.BOLD)
        header.gravity = Gravity.CENTER
        header.setBackgroundColor(Color.rgb(20, 40, 75))
        header.setPadding(16, 22, 16, 22)
        root.addView(header)

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.setPadding(5, 8, 5, 8)

        listOf("Расписание", "Личные встречи", "Игрок").forEach { name ->
            val button = Button(this)
            button.text = name
            button.textSize = 11f
            tabs.addView(button, LinearLayout.LayoutParams(0, 55, 1f))
            button.setOnClickListener {
                when (name) {
                    "Расписание" -> loadSchedule()
                    "Личные встречи" -> showMessage("Введите двух игроков для поиска личных встреч.")
                    "Игрок" -> showPlayerSearch()
                }
            }
        }

        root.addView(tabs)

        val scroll = ScrollView(this)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(16, 12, 16, 20)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)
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
                    addText("Ошибка загрузки: ${e.message}", 16f)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                runOnUiThread {
                    content.removeAllViews()
                    try {
                        val matches = JSONArray(body)
                        addText("Ближайшие матчи", 21f)
                        for (i in 0 until matches.length()) {
                            val match = matches.getJSONObject(i)
                            val p1 = match.optJSONObject("player1")
                            val p2 = match.optJSONObject("player2")
                            val name1 = p1?.optString("firstName", "") ?: ""
                            val name2 = p2?.optString("firstName", "") ?: ""
                            val score1 = match.optString("player1Score", "-")
                            val score2 = match.optString("player2Score", "-")
                            addText("$name1  $score1 : $score2  $name2", 16f)
                        }
                    } catch (e: Exception) {
                        addText("Не удалось обработать ответ сервера.", 16f)
                    }
                }
            }
        })
    }

    private fun showPlayerSearch() {
        content.removeAllViews()
        addText("Поиск игрока", 21f)

        val input = EditText(this)
        input.hint = "Введите ID игрока"
        input.inputType = 2
        content.addView(input)

        val button = Button(this)
        button.text = "Найти"
        content.addView(button)

        button.setOnClickListener {
            val id = input.text.toString().trim()
            if (id.isNotEmpty()) loadPlayer(id)
        }
    }

    private fun loadPlayer(id: String) {
        content.removeAllViews()
        addText("Загрузка игрока...", 17f)

        val request = Request.Builder()
            .url("https://tabletennis.setkacup.com/api/Players/ru/$id")
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    content.removeAllViews()
                    addText("Ошибка: ${e.message}", 16f)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                runOnUiThread {
                    content.removeAllViews()
                    addText(body, 14f)
                }
            }
        })
    }

    private fun showMessage(message: String) {
        content.removeAllViews()
        addText(message, 17f)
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
