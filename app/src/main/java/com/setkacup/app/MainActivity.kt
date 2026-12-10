
package com.setkacup.app

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : Activity() {

    private val client = OkHttpClient()
    private lateinit var content: LinearLayout
    private lateinit var scheduleTab: TextView
    private lateinit var liveTab: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var currentPage = "SCHEDULE"
    private var liveCall: Call? = null
    private var liveLoading = false
    private var liveCountText: TextView? = null
    private var liveEmptyText: TextView? = null
    private var returnToPage = "SCHEDULE"
    private var detailRequestToken = 0

    private data class HistoryMatch(
        val matchId: String,
        val player1Id: String,
        val player2Id: String,
        val name1: String,
        val name2: String,
        val score1: String,
        val score2: String,
        val date: String,
        val sets: List<String>,
        val winnerId: String
    )

    private data class LiveCardViews(
        val card: LinearLayout,
        val time: TextView,
        val score: TextView,
        val sets: TextView
    )

    private val liveCards = LinkedHashMap<String, LiveCardViews>()

    private val countryCache = ConcurrentHashMap<String, String>()
    private val playerNameCache = ConcurrentHashMap<String, String>()
    private val profileLoaded = ConcurrentHashMap<String, Boolean>()

    private val liveRefreshRunnable = object : Runnable {
        override fun run() {
            if (currentPage == "LIVE") {
                loadLive()
                handler.postDelayed(this, 3000)
            }
        }
    }

    private data class ScheduleMatch(
        val player1Id: String,
        val player2Id: String,
        val name1: String,
        val name2: String,
        val time: String
    )

    private data class LiveMatch(
        val matchId: String,
        val player1Id: String,
        val player2Id: String,
        val name1: String,
        val name2: String,
        val score1: String,
        val score2: String,
        val time: String,
        val sets: List<String>
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.rgb(9, 18, 32))

        val header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.gravity = Gravity.CENTER
        header.setPadding(dp(16), dp(20), dp(16), dp(18))
        header.setBackgroundColor(Color.rgb(15, 31, 53))

        val title = makeText(
            "SETKA CUP",
            26f,
            Color.WHITE,
            true
        )
        title.gravity = Gravity.CENTER
        header.addView(title)

        val subtitle = makeText(
            "НАСТОЛЬНЫЙ ТЕННИС",
            11f,
            Color.rgb(135, 165, 195),
            true
        )
        subtitle.gravity = Gravity.CENTER
        header.addView(subtitle)

        root.addView(header)

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.setPadding(dp(12), dp(10), dp(12), dp(10))
        tabs.setBackgroundColor(Color.rgb(12, 25, 43))

        scheduleTab = makeTab("БЛИЖАЙШИЕ МАТЧИ")
        liveTab = makeTab("LIVE МАТЧИ")

        tabs.addView(
            scheduleTab,
            LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                marginEnd = dp(5)
            }
        )

        tabs.addView(
            liveTab,
            LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                marginStart = dp(5)
            }
        )

        root.addView(tabs)

        val scroll = ScrollView(this)
        scroll.isFillViewport = true

        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(15), dp(14), dp(15), dp(24))

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)

        scheduleTab.setOnClickListener {
            openSchedule()
        }

        liveTab.setOnClickListener {
            openLive()
        }

        openSchedule()
    }

    private fun makeTab(value: String): TextView {
        val tab = makeText(value, 12f, Color.WHITE, true)
        tab.gravity = Gravity.CENTER
        tab.setPadding(dp(5), 0, dp(5), 0)
        tab.background = roundedBackground(
            Color.rgb(28, 43, 63),
            12
        )
        return tab
    }

    private fun updateTabs() {
        if (currentPage == "SCHEDULE") {
            scheduleTab.background = roundedBackground(
                Color.rgb(35, 190, 120),
                12
            )
            scheduleTab.setTextColor(Color.rgb(5, 30, 25))

            liveTab.background = roundedBackground(
                Color.rgb(28, 43, 63),
                12
            )
            liveTab.setTextColor(Color.WHITE)
        } else {
            liveTab.background = roundedBackground(
                Color.rgb(35, 190, 120),
                12
            )
            liveTab.setTextColor(Color.rgb(5, 30, 25))

            scheduleTab.background = roundedBackground(
                Color.rgb(28, 43, 63),
                12
            )
            scheduleTab.setTextColor(Color.WHITE)
        }
    }

    private fun openSchedule() {
        currentPage = "SCHEDULE"
        handler.removeCallbacks(liveRefreshRunnable)
        liveCall?.cancel()
        updateTabs()
        loadSchedule()
    }

    private fun openLive() {
        currentPage = "LIVE"
        updateTabs()

        liveCall?.cancel()
        liveLoading = false
        liveCards.clear()
        content.removeAllViews()

        addText("LIVE МАТЧИ", 21f, Color.WHITE, true)
        addText(
            "Текущие матчи • обновление каждые 3 секунды",
            13f,
            Color.rgb(145, 165, 185)
        )

        liveCountText = makeText(
            "Загрузка LIVE...",
            13f,
            Color.rgb(145, 165, 185)
        )
        liveCountText?.setPadding(0, dp(8), 0, dp(8))
        content.addView(liveCountText)

        liveEmptyText = makeText(
            "Сейчас нет подходящих LIVE-матчей.",
            15f,
            Color.rgb(190, 205, 220)
        )
        liveEmptyText?.gravity = Gravity.CENTER
        liveEmptyText?.setPadding(dp(18), dp(25), dp(18), dp(25))
        liveEmptyText?.background = roundedBackground(
            Color.rgb(20, 36, 57),
            16
        )
        liveEmptyText?.visibility = ViewGroup.GONE
        content.addView(liveEmptyText)

        startLiveRefresh()
    }

    private fun startLiveRefresh() {
        handler.removeCallbacks(liveRefreshRunnable)
        handler.post(liveRefreshRunnable)
    }

    override fun onStart() {
        super.onStart()

        if (currentPage == "LIVE") {
            startLiveRefresh()
        }
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(liveRefreshRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        liveCall?.cancel()
        super.onDestroy()
    }

    // ---------------- РАСПИСАНИЕ ----------------

    private fun loadSchedule() {
        content.removeAllViews()
        addText("БЛИЖАЙШИЕ МАТЧИ", 21f, Color.WHITE, true)
        addText("Загрузка расписания...", 15f)

        val request = Request.Builder()
            .url("https://tabletennis.setkacup.com/api/Matches/nearest/ru")
            .build()

        client.newCall(request).enqueue(object : Callback {

            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    if (currentPage != "SCHEDULE") return@runOnUiThread

                    content.removeAllViews()
                    addText("Ошибка соединения: ${e.message}", 15f)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val successful = response.isSuccessful
                val code = response.code
                val body = response.body?.string() ?: ""

                runOnUiThread {
                    if (currentPage != "SCHEDULE") return@runOnUiThread

                    if (!successful) {
                        content.removeAllViews()
                        addText("Ошибка сервера: $code", 15f)
                        return@runOnUiThread
                    }

                    try {
                        val matches = JSONArray(body)
                        loadPlayerCountries(matches)
                    } catch (e: Exception) {
                        content.removeAllViews()
                        addText("Ошибка обработки данных: ${e.message}", 15f)
                    }
                }
            }
        })
    }

    private fun loadPlayerCountries(matches: JSONArray) {
        val schedule = mutableListOf<ScheduleMatch>()
        val playerIds = mutableSetOf<String>()

        for (i in 0 until matches.length()) {
            val match = matches.getJSONObject(i)

            val male1 = match.optBoolean("player1Gender", false)
            val male2 = match.optBoolean("player2Gender", false)

            if (!male1 || !male2) continue

            val id1 = match.optString("player1Id", "")
            val id2 = match.optString("player2Id", "")

            val name1 = match.optString("player1FirstName") +
                " " + match.optString("player1LastName")

            val name2 = match.optString("player2FirstName") +
                " " + match.optString("player2LastName")

            schedule.add(
                ScheduleMatch(
                    id1,
                    id2,
                    name1.trim(),
                    name2.trim(),
                    formatTime(match.optString("startDate"))
                )
            )

            if (id1.isNotBlank() && id1 != "0") playerIds.add(id1)
            if (id2.isNotBlank() && id2 != "0") playerIds.add(id2)
        }

        if (schedule.isEmpty()) {
            showFilteredMatches(schedule, emptyMap())
            return
        }

        addLoadingMessage("Проверка стран игроков...")

        resolveCountries(playerIds) { countries ->
            runOnUiThread {
                if (currentPage == "SCHEDULE") {
                    showFilteredMatches(schedule, countries)
                }
            }
        }
    }

    private fun showFilteredMatches(
        schedule: List<ScheduleMatch>,
        countries: Map<String, String>
    ) {
        content.removeAllViews()
        addText("БЛИЖАЙШИЕ МАТЧИ", 21f, Color.WHITE, true)

        var shown = 0

        for (match in schedule) {
            val country1 = countries[match.player1Id] ?: ""
            val country2 = countries[match.player2Id] ?: ""

            if (isExcludedCountry(country1) ||
                isExcludedCountry(country2)) {
                continue
            }

            addScheduleCard(match)
            shown++
        }

        if (shown == 0) {
            addEmptyMessage("Подходящих матчей пока нет.")
        } else {
            addText("Найдено матчей: $shown", 13f, Color.rgb(145, 165, 185))
        }
    }

    // ---------------- LIVE ----------------

    private fun loadLive() {
        if (liveLoading || currentPage != "LIVE") return
        liveLoading = true

        val request = Request.Builder()
            .url("https://tabletennis.setkacup.com/api/Matches/widget/en")
            .build()

        val call = client.newCall(request)
        liveCall = call

        call.enqueue(object : Callback {

            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    liveLoading = false
                    if (currentPage != "LIVE" || call.isCanceled()) {
                        return@runOnUiThread
                    }

                    liveCountText?.text = "Не удалось обновить данные. Повтор через 3 секунды."
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val successful = response.isSuccessful
                val code = response.code
                val body = response.body?.string() ?: ""

                if (!successful) {
                    runOnUiThread {
                        liveLoading = false
                        if (currentPage == "LIVE") {
                            liveCountText?.text = "Ошибка сервера: $code"
                        }
                    }
                    return
                }

                try {
                    val array = JSONArray(body)
                    val liveMatches = mutableListOf<LiveMatch>()
                    val playerIds = mutableSetOf<String>()

                    for (i in 0 until array.length()) {
                        val match = array.getJSONObject(i)

                        if (match.optInt("statusId", 0) != 2) continue

                        val player1 = match.optJSONObject("player1") ?: continue
                        val player2 = match.optJSONObject("player2") ?: continue

                        val male1 = player1.optBoolean("gender", false)
                        val male2 = player2.optBoolean("gender", false)
                        if (!male1 || !male2) continue

                        val id1 = player1.optString("id", "")
                        val id2 = player2.optString("id", "")

                        val name1 = (
                            player1.optString("firstName") + " " +
                            player1.optString("lastName")
                        ).trim()

                        val name2 = (
                            player2.optString("firstName") + " " +
                            player2.optString("lastName")
                        ).trim()

                        val sets = mutableListOf<String>()
                        val setArray = match.optJSONArray("setScores") ?: JSONArray()

                        for (j in 0 until setArray.length()) {
                            val set = setArray.optJSONObject(j) ?: continue
                            val p1 = set.optString("p1Score", "0")
                            val p2 = set.optString("p2Score", "0")
                            sets.add("$p1 : $p2")
                        }

                        liveMatches.add(
                            LiveMatch(
                                match.optString("id", ""),
                                id1,
                                id2,
                                name1,
                                name2,
                                match.optString("player1Score", "0"),
                                match.optString("player2Score", "0"),
                                formatTime(match.optString("startDate")),
                                sets
                            )
                        )

                        if (id1.isNotBlank() && id1 != "0") playerIds.add(id1)
                        if (id2.isNotBlank() && id2 != "0") playerIds.add(id2)
                    }

                    resolveCountries(playerIds) { countries ->
                        val localizedMatches = liveMatches.map { match ->
                            val russianName1 = playerNameCache[match.player1Id].orEmpty()
                            val russianName2 = playerNameCache[match.player2Id].orEmpty()
                            match.copy(
                                name1 = russianName1.ifBlank { match.name1 },
                                name2 = russianName2.ifBlank { match.name2 }
                            )
                        }

                        runOnUiThread {
                            liveLoading = false
                            if (currentPage == "LIVE") {
                                showLiveMatches(localizedMatches, countries)
                            }
                        }
                    }

                } catch (e: Exception) {
                    runOnUiThread {
                        liveLoading = false
                        if (currentPage == "LIVE") {
                            liveCountText?.text = "Ошибка обработки LIVE: ${e.message}"
                        }
                    }
                }
            }
        })
    }

    private fun showLiveMatches(
        matches: List<LiveMatch>,
        countries: Map<String, String>
    ) {
        val filtered = matches.filter { match ->
            val country1 = countries[match.player1Id] ?: ""
            val country2 = countries[match.player2Id] ?: ""
            !isExcludedCountry(country1) && !isExcludedCountry(country2)
        }

        val activeIds = filtered.map { it.matchId }.toSet()

        // Убираем только карточки завершившихся матчей.
        val removedIds = liveCards.keys.filter { it !in activeIds }
        for (id in removedIds) {
            val oldCard = liveCards.remove(id)
            if (oldCard != null) {
                content.removeView(oldCard.card)
            }
        }

        // Обновляем существующие карточки или добавляем новые.
        for (match in filtered) {
            val id = match.matchId
            if (id.isBlank()) continue

            val views = liveCards[id] ?: createLiveCard(match).also {
                liveCards[id] = it
                content.addView(it.card)
            }

            updateLiveCard(views, match)
        }

        liveCountText?.text =
            "Активных матчей: ${filtered.size}  •  обновлено"

        liveEmptyText?.visibility =
            if (filtered.isEmpty()) ViewGroup.VISIBLE else ViewGroup.GONE
    }

    // ---------------- ПРОВЕРКА СТРАН ----------------

    private fun resolveCountries(
        playerIds: Set<String>,
        onComplete: (Map<String, String>) -> Unit
    ) {
        val missing = playerIds.filter {
            !profileLoaded.containsKey(it)
        }

        if (missing.isEmpty()) {
            onComplete(ConcurrentHashMap(countryCache))
            return
        }

        val remaining = AtomicInteger(missing.size)

        for (playerId in missing) {
            val request = Request.Builder()
                .url("https://tabletennis.setkacup.com/api/Players/ru/$playerId")
                .build()

            client.newCall(request).enqueue(object : Callback {

                override fun onFailure(call: Call, e: IOException) {
                    countryCache[playerId] = ""
                    playerNameCache[playerId] = ""
                    profileLoaded[playerId] = true
                    finishCountryLookup(remaining, onComplete)
                }

                override fun onResponse(call: Call, response: Response) {
                    val body = response.body?.string() ?: ""

                    try {
                        if (response.isSuccessful) {
                            val profile = JSONObject(body)
                            countryCache[playerId] = extractCountry(profile)
                            val firstName = profile.optString("firstName", "").trim()
                            val lastName = profile.optString("lastName", "").trim()
                            playerNameCache[playerId] = "$firstName $lastName".trim()
                        } else {
                            countryCache[playerId] = ""
                            playerNameCache[playerId] = ""
                        }
                    } catch (e: Exception) {
                        countryCache[playerId] = ""
                        playerNameCache[playerId] = ""
                    }

                    profileLoaded[playerId] = true
                    finishCountryLookup(remaining, onComplete)
                }
            })
        }
    }

    private fun finishCountryLookup(
        remaining: AtomicInteger,
        onComplete: (Map<String, String>) -> Unit
    ) {
        if (remaining.decrementAndGet() == 0) {
            onComplete(ConcurrentHashMap(countryCache))
        }
    }

    private fun extractCountry(profile: JSONObject): String {
        val country = profile.opt("country")

        return when (country) {
            is String -> country
            is JSONObject -> {
                country.optString("code", "") + " " +
                    country.optString("name", "")
            }
            else -> ""
        }
    }

    private fun isExcludedCountry(country: String): Boolean {
        val value = country.lowercase(Locale.ROOT)

        return Regex("""(^|[^a-z])(cz|ro)([^a-z]|$)""")
            .containsMatchIn(value)
    }

    // ---------------- КАРТОЧКИ ----------------

    private fun addScheduleCard(match: ScheduleMatch) {
        val card = createCard()

        val time = makeText(
            "НАЧАЛО • ${match.time}",
            12f,
            Color.rgb(145, 165, 185),
            true
        )
        card.addView(time)

        addPlayerName(card, match.name1)
        addPlayerName(card, match.name2)
        card.isClickable = true
        card.setOnClickListener {
            openMatchDetails(
                match.player1Id, match.player2Id,
                localizedPlayerName(match.player1Id, match.name1),
                localizedPlayerName(match.player2Id, match.name2),
                "${match.time}"
            )
        }

        content.addView(card)
    }

    private fun createLiveCard(match: LiveMatch): LiveCardViews {
        val card = createCard()

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL

        val liveLabel = makeText(
            "● LIVE",
            13f,
            Color.rgb(45, 220, 135),
            true
        )
        top.addView(
            liveLabel,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val time = makeText(
            match.time,
            12f,
            Color.rgb(145, 165, 185)
        )
        time.gravity = Gravity.END
        top.addView(time)
        card.addView(top)

        val names = LinearLayout(this)
        names.orientation = LinearLayout.HORIZONTAL
        names.gravity = Gravity.CENTER_VERTICAL
        names.setPadding(0, dp(14), 0, dp(10))

        val players = LinearLayout(this)
        players.orientation = LinearLayout.VERTICAL

        val name1 = makeText(match.name1, 15f, Color.WHITE, true)
        players.addView(name1)

        val name2 = makeText(match.name2, 15f, Color.WHITE, true)
        name2.setPadding(0, dp(9), 0, 0)
        players.addView(name2)

        names.addView(
            players,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val score = makeText(
            "${match.score1} : ${match.score2}",
            25f,
            Color.rgb(45, 220, 135),
            true
        )
        score.gravity = Gravity.CENTER
        names.addView(score)
        card.addView(names)

        val divider = TextView(this)
        divider.setBackgroundColor(Color.rgb(42, 60, 80))
        card.addView(
            divider,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
            )
        )

        val setsTitle = makeText(
            "СЧЁТ ПО ПАРТИЯМ",
            10f,
            Color.rgb(145, 165, 185),
            true
        )
        setsTitle.setPadding(0, dp(10), 0, dp(5))
        card.addView(setsTitle)

        val sets = makeText("", 14f, Color.WHITE, true)
        card.addView(sets)

        card.isClickable = true
        card.setOnClickListener {
            openMatchDetails(
                match.player1Id, match.player2Id,
                localizedPlayerName(match.player1Id, match.name1),
                localizedPlayerName(match.player2Id, match.name2),
                match.time
            )
        }

        return LiveCardViews(card, time, score, sets)
    }

    private fun updateLiveCard(views: LiveCardViews, match: LiveMatch) {
        views.time.text = match.time
        views.score.text = "${match.score1} : ${match.score2}"

        views.sets.text = if (match.sets.isEmpty()) {
            "Пока нет данных"
        } else {
            match.sets.mapIndexed { index, value ->
                "${index + 1}:  $value"
            }.joinToString("     ")
        }
    }

    private fun localizedPlayerName(playerId: String, fallback: String): String {
        return playerNameCache[playerId]?.takeIf { it.isNotBlank() } ?: fallback
    }

    // ---------------- ПОДРОБНОСТИ МАТЧА ----------------

    private fun openMatchDetails(
        player1Id: String,
        player2Id: String,
        name1: String,
        name2: String,
        matchTime: String
    ) {
        if (player1Id.isBlank() || player2Id.isBlank()) return
        returnToPage = if (currentPage == "LIVE") "LIVE" else "SCHEDULE"
        currentPage = "DETAILS"
        handler.removeCallbacks(liveRefreshRunnable)
        liveCall?.cancel()
        liveLoading = false
        detailRequestToken++
        val token = detailRequestToken

        content.removeAllViews()
        val back = makeText("‹  НАЗАД К МАТЧАМ", 14f, Color.rgb(45, 220, 135), true)
        back.setPadding(0, dp(8), 0, dp(18))
        back.isClickable = true
        back.setOnClickListener {
            if (returnToPage == "LIVE") openLive() else openSchedule()
        }
        content.addView(back)

        addText("ЛИЧНЫЕ ВСТРЕЧИ", 21f, Color.WHITE, true)
        addText("$name1  —  $name2", 16f, Color.WHITE, true)
        addText("Матч: $matchTime", 12f, Color.rgb(145, 165, 185))
        addText("Загружаем статистику...", 14f)

        val loadingIndex = content.childCount - 1
        val request = Request.Builder()
            .url("https://tabletennis.setkacup.com/api/Players/ru/compare?player1Id=$player1Id&player2Id=$player2Id")
            .build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    if (currentPage == "DETAILS" && token == detailRequestToken) {
                        if (loadingIndex < content.childCount) content.removeViewAt(loadingIndex)
                        addText("Не удалось загрузить личные встречи: ${e.message}", 13f)
                        loadBothPlayerHistories(player1Id, player2Id, name1, name2, token)
                    }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val ok = response.isSuccessful
                val body = response.body?.string() ?: ""
                try {
                    val root = if (ok) JSONObject(body) else JSONObject()
                    val array = root.optJSONArray("matches") ?: JSONArray()
                    val h2h = mutableListOf<HistoryMatch>()
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val parsed = parseHistoryMatch(item)
                        if (parsed != null) h2h.add(parsed)
                    }
                    h2h.sortByDescending { it.date }
                    runOnUiThread {
                        if (currentPage != "DETAILS" || token != detailRequestToken) return@runOnUiThread
                        if (loadingIndex < content.childCount) content.removeViewAt(loadingIndex)
                        renderHeadToHead(h2h, player1Id, player2Id, name1, name2)
                        loadBothPlayerHistories(player1Id, player2Id, name1, name2, token)
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        if (currentPage == "DETAILS" && token == detailRequestToken) {
                            if (loadingIndex < content.childCount) content.removeViewAt(loadingIndex)
                            addText("Ошибка обработки личных встреч: ${e.message}", 13f)
                            loadBothPlayerHistories(player1Id, player2Id, name1, name2, token)
                        }
                    }
                }
            }
        })
    }

    private fun renderHeadToHead(
        matches: List<HistoryMatch>,
        player1Id: String,
        player2Id: String,
        name1: String,
        name2: String
    ) {
        val valid = matches.filter { it.player1Id.isNotBlank() && it.player2Id.isNotBlank() }
            .take(20)
        var wins1 = 0
        var wins2 = 0
        for (m in valid) {
            val winner = m.winnerId.ifBlank {
                when {
                    (m.score1.toIntOrNull() ?: 0) > (m.score2.toIntOrNull() ?: 0) -> m.player1Id
                    (m.score2.toIntOrNull() ?: 0) > (m.score1.toIntOrNull() ?: 0) -> m.player2Id
                    else -> ""
                }
            }
            if (winner == player1Id) wins1++ else if (winner == player2Id) wins2++
        }
        addText("Всего найдено: ${valid.size}  •  Победы: $wins1 — $wins2", 14f, Color.rgb(45, 220, 135), true)
        if (valid.isEmpty()) {
            addEmptyMessage("Личных встреч не найдено.")
            return
        }
        for (m in valid) addHistoryCard(m)
    }

    private fun loadBothPlayerHistories(
        player1Id: String,
        player2Id: String,
        name1: String,
        name2: String,
        token: Int
    ) {
        addText("ИСТОРИЯ ИГР ИГРОКОВ", 20f, Color.WHITE, true)
        addText("Загружаем последние матчи каждого игрока...", 13f)
        val firstLoading = content.childCount - 1
        loadPlayerHistory(player1Id) { first ->
            if (currentPage != "DETAILS" || token != detailRequestToken) return@loadPlayerHistory
            runOnUiThread {
                if (currentPage != "DETAILS" || token != detailRequestToken) return@runOnUiThread
                if (firstLoading < content.childCount) content.removeViewAt(firstLoading)
                addText("${name1} — последние 20 матчей", 16f, Color.WHITE, true)
                if (first.isEmpty()) addEmptyMessage("История матчей не найдена.")
                else first.take(20).forEach { addHistoryCard(it) }
            }
            loadPlayerHistory(player2Id) { second ->
                if (currentPage != "DETAILS" || token != detailRequestToken) return@loadPlayerHistory
                runOnUiThread {
                    if (currentPage != "DETAILS" || token != detailRequestToken) return@runOnUiThread
                    addText("${name2} — последние 20 матчей", 16f, Color.WHITE, true)
                    if (second.isEmpty()) addEmptyMessage("История матчей не найдена.")
                    else second.take(20).forEach { addHistoryCard(it) }
                }
            }
        }
    }

    private fun loadPlayerHistory(playerId: String, onComplete: (List<HistoryMatch>) -> Unit) {
        val request = Request.Builder()
            .url("https://tabletennis.setkacup.com/api/Players/ru/$playerId")
            .build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { onComplete(emptyList()) }
            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) { onComplete(emptyList()); return }
                try {
                    val profile = JSONObject(body)
                    val stats = profile.optJSONArray("tournamentStats") ?: JSONArray()
                    val tournamentIds = LinkedHashSet<String>()
                    for (i in 0 until stats.length()) {
                        val stat = stats.optJSONObject(i) ?: continue
                        var tid = stat.optString("tournamentId", "")
                        if (tid.isBlank()) tid = stat.optJSONObject("tournament")?.optString("id", "") ?: ""
                        if (tid.isBlank()) tid = stat.optString("id", "")
                        if (tid.isNotBlank() && tid != "0") tournamentIds.add(tid)
                    }
                    val ids = tournamentIds.toList().take(40)
                    if (ids.isEmpty()) { onComplete(emptyList()); return }
                    loadHistoryFromTournaments(playerId, ids, 0, mutableMapOf(), onComplete)
                } catch (_: Exception) { onComplete(emptyList()) }
            }
        })
    }

    private fun loadHistoryFromTournaments(
        playerId: String,
        tournamentIds: List<String>,
        index: Int,
        collected: MutableMap<String, HistoryMatch>,
        onComplete: (List<HistoryMatch>) -> Unit
    ) {
        val sorted = collected.values.sortedByDescending { it.date }
        if (sorted.size >= 20 || index >= tournamentIds.size) {
            onComplete(sorted.take(20))
            return
        }
        val tid = tournamentIds[index]
        val url = "https://tabletennis.setkacup.com/api/Matches/ru?playerId=$playerId&tournamentId=$tid"
        val request = Request.Builder().url(url).build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                loadHistoryFromTournaments(playerId, tournamentIds, index + 1, collected, onComplete)
            }
            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                try {
                    if (response.isSuccessful) {
                        val array = JSONArray(body)
                        for (i in 0 until array.length()) {
                            val item = array.optJSONObject(i) ?: continue
                            if (item.optInt("statusId", 0) != 3) continue
                            val parsed = parseHistoryMatch(item) ?: continue
                            if (parsed.player1Id == playerId || parsed.player2Id == playerId) {
                                collected[parsed.matchId] = parsed
                            }
                        }
                    }
                } catch (_: Exception) { }
                loadHistoryFromTournaments(playerId, tournamentIds, index + 1, collected, onComplete)
            }
        })
    }

    private fun parseHistoryMatch(item: JSONObject): HistoryMatch? {
        val p1 = item.optJSONObject("player1") ?: return null
        val p2 = item.optJSONObject("player2") ?: return null
        val id1 = p1.optString("id", "")
        val id2 = p2.optString("id", "")
        if (id1.isBlank() || id2.isBlank()) return null
        val sets = mutableListOf<String>()
        val setArray = item.optJSONArray("setScores") ?: JSONArray()
        for (i in 0 until setArray.length()) {
            val set = setArray.optJSONObject(i) ?: continue
            sets.add("${set.optString("p1Score", "0")}:${set.optString("p2Score", "0")}")
        }
        val winner = item.optJSONObject("winner")?.optString("id", "") ?: ""
        val id = item.optString("id", "")
        if (id.isBlank()) return null
        return HistoryMatch(
            id, id1, id2,
            localizedPlayerName(id1, "${p1.optString("firstName")} ${p1.optString("lastName")}".trim()),
            localizedPlayerName(id2, "${p2.optString("firstName")} ${p2.optString("lastName")}".trim()),
            item.optString("player1Score", "0"),
            item.optString("player2Score", "0"),
            item.optString("startDate", ""), sets, winner
        )
    }

    private fun addHistoryCard(match: HistoryMatch) {
        val card = createCard()
        val date = makeText(formatDate(match.date), 11f, Color.rgb(145, 165, 185), true)
        card.addView(date)
        val score = makeText("${match.name1}   ${match.score1} : ${match.score2}   ${match.name2}", 14f, Color.WHITE, true)
        card.addView(score)
        if (match.sets.isNotEmpty()) {
            val sets = makeText("Партии: ${match.sets.joinToString("   ")}", 12f, Color.rgb(175, 195, 215))
            card.addView(sets)
        }
        content.addView(card)
    }

    private fun formatDate(value: String): String {
        if (value.isBlank()) return "Дата неизвестна"
        return try {
            val input = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            input.timeZone = TimeZone.getTimeZone("UTC")
            val date = input.parse(value) ?: return value
            val output = SimpleDateFormat("dd.MM.yyyy  HH:mm", Locale.getDefault())
            output.timeZone = TimeZone.getDefault()
            output.format(date)
        } catch (_: Exception) { value }
    }

    private fun createCard(): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(14), dp(16), dp(14))
        card.background = roundedBackground(
            Color.rgb(20, 36, 57),
            16
        )
        card.elevation = dp(3).toFloat()

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = dp(12)

        card.layoutParams = params
        return card
    }

    private fun addPlayerName(card: LinearLayout, name: String) {
        val player = makeText(
            name,
            17f,
            Color.WHITE,
            true
        )
        player.setPadding(0, dp(12), 0, dp(3))
        card.addView(player)
    }

    private fun addEmptyMessage(message: String) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(dp(18), dp(25), dp(18), dp(25))
        box.background = roundedBackground(
            Color.rgb(20, 36, 57),
            16
        )

        val text = makeText(
            message,
            15f,
            Color.rgb(190, 205, 220)
        )
        text.gravity = Gravity.CENTER
        box.addView(text)

        content.addView(box)
    }

    private fun addLoadingMessage(message: String) {
        content.removeAllViews()
        addText(message, 15f)
    }

    // ---------------- ВСПОМОГАТЕЛЬНЫЕ ФУНКЦИИ ----------------

    private fun addText(
        value: String,
        size: Float,
        color: Int = Color.rgb(205, 218, 232),
        bold: Boolean = false
    ) {
        val text = makeText(value, size, color, bold)
        text.setPadding(0, dp(8), 0, dp(8))
        content.addView(text)
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        val text = TextView(this)
        text.text = value
        text.textSize = size
        text.setTextColor(color)

        if (bold) {
            text.setTypeface(null, Typeface.BOLD)
        }

        return text
    }

    private fun roundedBackground(
        color: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun formatTime(value: String): String {
        return try {
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'"
            )

            var date: Date? = null

            for (pattern in patterns) {
                try {
                    val input = SimpleDateFormat(pattern, Locale.US)
                    input.timeZone = TimeZone.getTimeZone("UTC")
                    date = input.parse(value)
                    if (date != null) break
                } catch (_: Exception) {
                }
            }

            if (date == null) return value

            val output = SimpleDateFormat("HH:mm", Locale.getDefault())
            output.timeZone = TimeZone.getDefault()
            output.format(date)

        } catch (e: Exception) {
            value
        }
    }
}
