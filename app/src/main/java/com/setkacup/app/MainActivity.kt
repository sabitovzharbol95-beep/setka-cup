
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
    private lateinit var mainScroll: ScrollView
    private lateinit var scheduleTab: TextView
    private lateinit var liveTab: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var currentPage = "SCHEDULE"
    private var liveCall: Call? = null
    private var liveLoading = false
    private var liveCountText: TextView? = null
    private var liveEmptyText: TextView? = null
    private var returnToPage = "SCHEDULE"
    private var scheduleRequestToken = 0
    private var scheduleCacheReady = false
    private var cachedSchedule: List<ScheduleMatch> = emptyList()
    private var cachedScheduleCountries: Map<String, String> = emptyMap()
    private var scheduleScrollY = 0
    private var detailRequestToken = 0
    private var detailPlayer1Id = ""
    private var detailPlayer2Id = ""
    private var detailName1 = ""
    private var detailName2 = ""
    private var detailH2h = emptyList<HistoryMatch>()
    private var detailHistory1 = emptyList<HistoryMatch>()
    private var detailHistory2 = emptyList<HistoryMatch>()
    private var detailSelectedTab = "H2H"
    private var detailWins1 = 0
    private var detailWins2 = 0
    private var detailWinView1: TextView? = null
    private var detailWinView2: TextView? = null
    private var detailHistory1Loaded = false
    private var detailHistory2Loaded = false
    private var detailTabs: LinearLayout? = null
    private var detailHeader: LinearLayout? = null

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
                handler.postDelayed(this, 333)
            }
        }
    }

    private data class ScheduleMatch(
        val matchId: String,
        val player1Id: String,
        val player2Id: String,
        val name1: String,
        val name2: String,
        val time: String,
        val startMillis: Long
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
        root.setBackgroundColor(Color.rgb(242, 245, 250))

        val header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.gravity = Gravity.CENTER
        header.setPadding(dp(16), dp(13), dp(16), dp(12))
        header.setBackgroundColor(Color.rgb(16, 35, 66))

        val title = makeText(
            "SETKA CUP",
            23f,
            Color.WHITE,
            true
        )
        title.gravity = Gravity.CENTER
        header.addView(title)

        val subtitle = makeText(
            "НАСТОЛЬНЫЙ ТЕННИС",
            10f,
            Color.rgb(185, 202, 225),
            true
        )
        subtitle.gravity = Gravity.CENTER
        header.addView(subtitle)

        root.addView(header)

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.setPadding(dp(10), dp(7), dp(10), dp(7))
        tabs.setBackgroundColor(Color.rgb(16, 35, 66))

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

        mainScroll = ScrollView(this)
        mainScroll.isFillViewport = true

        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(11), dp(10), dp(11), dp(18))

        mainScroll.addView(content)

        root.addView(
            mainScroll,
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

    @Deprecated("Deprecated in Android API; retained for compatibility with this app's minimum SDK")
    override fun onBackPressed() {
        if (currentPage == "DETAILS") {
            if (returnToPage == "LIVE") openLive() else restoreSchedule()
            return
        }
        super.onBackPressed()
    }

    private fun makeTab(value: String): TextView {
        val tab = makeText(value, 10.5f, Color.rgb(205, 216, 232), true)
        tab.gravity = Gravity.CENTER
        tab.setPadding(dp(5), 0, dp(5), 0)
        tab.background = roundedBackground(
            Color.rgb(34, 55, 88),
            10
        )
        return tab
    }

    private fun updateTabs() {
        if (currentPage == "SCHEDULE") {
            scheduleTab.background = roundedBackground(
                Color.rgb(35, 112, 235),
                10
            )
            scheduleTab.setTextColor(Color.WHITE)

            liveTab.background = roundedBackground(
                Color.rgb(34, 55, 88),
                10
            )
            liveTab.setTextColor(Color.rgb(205, 216, 232))
        } else {
            liveTab.background = roundedBackground(
                Color.rgb(35, 112, 235),
                10
            )
            liveTab.setTextColor(Color.WHITE)

            scheduleTab.background = roundedBackground(
                Color.rgb(34, 55, 88),
                10
            )
            scheduleTab.setTextColor(Color.rgb(205, 216, 232))
        }
    }

    private fun openSchedule() {
        currentPage = "SCHEDULE"
        handler.removeCallbacks(liveRefreshRunnable)
        liveCall?.cancel()
        updateTabs()
        // Нажатие вкладки «Ближайшие матчи» означает явное обновление с сервера.
        loadSchedule()
    }

    /** Возвращает уже загруженное расписание из памяти, не обращаясь к API повторно. */
    private fun restoreSchedule() {
        currentPage = "SCHEDULE"
        handler.removeCallbacks(liveRefreshRunnable)
        liveCall?.cancel()
        updateTabs()

        if (!scheduleCacheReady) {
            loadSchedule()
            return
        }

        showFilteredMatches(cachedSchedule, cachedScheduleCountries)
        mainScroll.post { mainScroll.scrollTo(0, scheduleScrollY) }
    }

    private fun openLive() {
        currentPage = "LIVE"
        updateTabs()

        liveCall?.cancel()
        liveLoading = false
        liveCards.clear()
        content.removeAllViews()

        addText("LIVE МАТЧИ", 17f, Color.rgb(20, 42, 76), true)
        addText(
            "Текущие матчи • обновление 3 раза в секунду",
            11f,
            Color.rgb(112, 125, 145)
        )

        liveCountText = makeText(
            "Загрузка LIVE...",
            13f,
            Color.rgb(125, 130, 140)
        )
        liveCountText?.setPadding(0, dp(8), 0, dp(8))
        content.addView(liveCountText)

        liveEmptyText = makeText(
            "Сейчас нет подходящих LIVE-матчей.",
            15f,
            Color.rgb(95, 100, 110)
        )
        liveEmptyText?.gravity = Gravity.CENTER
        liveEmptyText?.setPadding(dp(18), dp(25), dp(18), dp(25))
        liveEmptyText?.background = roundedBackground(
            Color.WHITE,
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
        scheduleCacheReady = false
        scheduleRequestToken++
        val token = scheduleRequestToken

        content.removeAllViews()
        addText("БЛИЖАЙШИЕ МАТЧИ", 17f, Color.rgb(20, 42, 76), true)
        addText("Загрузка матчей на ближайшие 24 часа...", 15f)

        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        dateFormat.timeZone = TimeZone.getDefault()
        val today = Calendar.getInstance()
        val tomorrow = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val dates = listOf(dateFormat.format(today.time), dateFormat.format(tomorrow.time))
        val tournaments = Collections.synchronizedMap(LinkedHashMap<String, JSONObject>())
        val remaining = AtomicInteger(dates.size)
        val errors = AtomicInteger(0)

        for (date in dates) {
            val request = Request.Builder()
                .url("https://tabletennis.setkacup.com/api/Tournaments/ru?date=$date")
                .build()

            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    errors.incrementAndGet()
                    finishTournamentDateLoad(remaining, tournaments, errors, token)
                }

                override fun onResponse(call: Call, response: Response) {
                    val successful = response.isSuccessful
                    val body = response.body?.string() ?: ""
                    if (successful) {
                        try {
                            val array = JSONArray(body)
                            synchronized(tournaments) {
                                for (i in 0 until array.length()) {
                                    val item = array.optJSONObject(i) ?: continue
                                    val id = item.optString("id", "")
                                    if (id.isNotBlank() && id != "0") tournaments[id] = item
                                }
                            }
                        } catch (_: Exception) {
                            errors.incrementAndGet()
                        }
                    } else {
                        errors.incrementAndGet()
                    }
                    finishTournamentDateLoad(remaining, tournaments, errors, token)
                }
            })
        }
    }

    private fun finishTournamentDateLoad(
        remaining: AtomicInteger,
        tournaments: Map<String, JSONObject>,
        errors: AtomicInteger,
        token: Int
    ) {
        if (remaining.decrementAndGet() != 0) return
        val ids = synchronized(tournaments) { tournaments.keys.toList() }
        runOnUiThread {
            if (currentPage != "SCHEDULE" || token != scheduleRequestToken) return@runOnUiThread
            if (ids.isEmpty()) {
                cachedSchedule = emptyList()
                cachedScheduleCountries = emptyMap()
                scheduleCacheReady = true
                content.removeAllViews()
                addText("БЛИЖАЙШИЕ МАТЧИ", 17f, Color.rgb(20, 42, 76), true)
                addEmptyMessage(if (errors.get() > 0) "Не удалось загрузить расписание. Проверьте интернет и попробуйте ещё раз." else "На ближайшие 24 часа турниры не запланированы.")
            } else {
                loadMatchesFromTournaments(ids, token)
            }
        }
    }

    private fun loadMatchesFromTournaments(tournamentIds: List<String>, token: Int) {
        content.removeAllViews()
        addText("БЛИЖАЙШИЕ МАТЧИ", 17f, Color.rgb(20, 42, 76), true)
        addText("Получаем матчи из ${tournamentIds.size} турниров...", 14f)

        val matchesById = ConcurrentHashMap<String, JSONObject>()
        val remaining = AtomicInteger(tournamentIds.size)

        for (tournamentId in tournamentIds) {
            val request = Request.Builder()
                .url("https://tabletennis.setkacup.com/api/Matches/ru?tournamentId=$tournamentId")
                .build()

            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    finishTournamentMatchesLoad(remaining, matchesById, token)
                }

                override fun onResponse(call: Call, response: Response) {
                    val body = response.body?.string() ?: ""
                    if (response.isSuccessful) {
                        try {
                            val array = JSONArray(body)
                            for (i in 0 until array.length()) {
                                val match = array.optJSONObject(i) ?: continue
                                val id = match.optString("id", "")
                                if (id.isNotBlank() && id != "0") matchesById.putIfAbsent(id, match)
                            }
                        } catch (_: Exception) { }
                    }
                    finishTournamentMatchesLoad(remaining, matchesById, token)
                }
            })
        }
    }

    private fun finishTournamentMatchesLoad(
        remaining: AtomicInteger,
        matchesById: ConcurrentHashMap<String, JSONObject>,
        token: Int
    ) {
        if (remaining.decrementAndGet() != 0) return

        val now = System.currentTimeMillis()
        val limit = now + 24L * 60L * 60L * 1000L
        val schedule = mutableListOf<ScheduleMatch>()
        val playerIds = mutableSetOf<String>()

        for (match in matchesById.values) {
            // 3 = завершённый матч. LIVE отображается в отдельной вкладке.
            if (match.optInt("statusId", 0) == 3) continue

            val player1 = match.optJSONObject("player1") ?: continue
            val player2 = match.optJSONObject("player2") ?: continue
            if (!player1.optBoolean("gender", false) || !player2.optBoolean("gender", false)) continue

            val startDate = match.optString("startDate", "")
            val startMillis = parseApiDate(startDate)?.time ?: continue
            if (startMillis < now || startMillis > limit) continue

            val id1 = player1.optString("id", "")
            val id2 = player2.optString("id", "")
            val name1 = (player1.optString("firstName") + " " + player1.optString("lastName")).trim()
            val name2 = (player2.optString("firstName") + " " + player2.optString("lastName")).trim()
            if (id1.isBlank() || id2.isBlank() || name1.isBlank() || name2.isBlank()) continue

            schedule.add(
                ScheduleMatch(
                    match.optString("id", ""), id1, id2, name1, name2,
                    formatScheduleTime(startMillis), startMillis
                )
            )
            playerIds.add(id1)
            playerIds.add(id2)
        }

        schedule.sortBy { it.startMillis }
        runOnUiThread {
            if (currentPage != "SCHEDULE" || token != scheduleRequestToken) return@runOnUiThread
            if (schedule.isEmpty()) {
                cachedSchedule = emptyList()
                cachedScheduleCountries = emptyMap()
                scheduleCacheReady = true
                content.removeAllViews()
                addText("БЛИЖАЙШИЕ МАТЧИ", 17f, Color.rgb(20, 42, 76), true)
                addEmptyMessage("Подходящих предстоящих матчей на ближайшие 24 часа нет.")
            } else {
                addLoadingMessage("Проверка стран игроков...")
                resolveCountries(playerIds) { countries ->
                    runOnUiThread {
                        if (currentPage == "SCHEDULE" && token == scheduleRequestToken) {
                            showFilteredMatches(schedule, countries)
                        }
                    }
                }
            }
        }
    }

    private fun showFilteredMatches(
        schedule: List<ScheduleMatch>,
        countries: Map<String, String>
    ) {
        // Сохраняем уже обработанные данные, чтобы возврат из карточки матча
        // не запускал повторную загрузку турниров, матчей и стран игроков.
        cachedSchedule = schedule.toList()
        cachedScheduleCountries = HashMap(countries)
        scheduleCacheReady = true

        content.removeAllViews()
        addText("БЛИЖАЙШИЕ МАТЧИ", 17f, Color.rgb(20, 42, 76), true)
        addText("Расписание на следующие 24 часа", 11f, Color.rgb(112, 125, 145))

        var shown = 0
        for (match in schedule) {
            val country1 = countries[match.player1Id] ?: ""
            val country2 = countries[match.player2Id] ?: ""
            if (isExcludedCountry(country1) || isExcludedCountry(country2)) continue
            addScheduleCard(match)
            shown++
        }

        if (shown == 0) {
            addEmptyMessage("Подходящих матчей пока нет.")
        } else {
            addText("Найдено матчей: $shown", 13f, Color.rgb(125, 130, 140))
        }
    }

    private fun formatScheduleTime(startMillis: Long): String {
        val matchCalendar = Calendar.getInstance().apply { timeInMillis = startMillis }
        val todayCalendar = Calendar.getInstance()
        val tomorrowCalendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(startMillis))
        return when {
            matchCalendar.get(Calendar.YEAR) == todayCalendar.get(Calendar.YEAR) &&
                matchCalendar.get(Calendar.DAY_OF_YEAR) == todayCalendar.get(Calendar.DAY_OF_YEAR) -> "СЕГОДНЯ • $time"
            matchCalendar.get(Calendar.YEAR) == tomorrowCalendar.get(Calendar.YEAR) &&
                matchCalendar.get(Calendar.DAY_OF_YEAR) == tomorrowCalendar.get(Calendar.DAY_OF_YEAR) -> "ЗАВТРА • $time"
            else -> SimpleDateFormat("dd.MM • HH:mm", Locale.getDefault()).format(Date(startMillis))
        }
    }

    private fun parseApiDate(value: String): Date? {
        if (value.isBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (pattern in patterns) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US)
                if (pattern.endsWith("'Z'")) parser.timeZone = TimeZone.getTimeZone("UTC")
                parser.isLenient = false
                val parsed = parser.parse(value)
                if (parsed != null) return parsed
            } catch (_: Exception) { }
        }
        return null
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
            match.time,
            12f,
            Color.rgb(125, 130, 140),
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
            11f,
            Color.rgb(220, 55, 70),
            true
        )
        top.addView(
            liveLabel,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val time = makeText(
            match.time,
            12f,
            Color.rgb(125, 130, 140)
        )
        time.gravity = Gravity.END
        top.addView(time)
        card.addView(top)

        val names = LinearLayout(this)
        names.orientation = LinearLayout.HORIZONTAL
        names.gravity = Gravity.CENTER_VERTICAL
        names.setPadding(0, dp(9), 0, dp(7))

        val players = LinearLayout(this)
        players.orientation = LinearLayout.VERTICAL

        val name1 = makeText(match.name1, 13f, Color.rgb(25, 43, 70), true)
        players.addView(name1)

        val name2 = makeText(match.name2, 13f, Color.rgb(25, 43, 70), true)
        name2.setPadding(0, dp(5), 0, 0)
        players.addView(name2)

        names.addView(
            players,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val score = makeText(
            "${match.score1} : ${match.score2}",
            22f,
            Color.rgb(25, 112, 235),
            true
        )
        score.gravity = Gravity.CENTER
        names.addView(score)
        card.addView(names)

        val divider = TextView(this)
        divider.setBackgroundColor(Color.rgb(225, 228, 234))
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
            Color.rgb(125, 130, 140),
            true
        )
        setsTitle.setPadding(0, dp(10), 0, dp(5))
        card.addView(setsTitle)

        val sets = makeText("", 14f, Color.rgb(35, 38, 45), true)
        card.addView(sets)

        card.isClickable = true
        card.setOnClickListener {
            openMatchDetails(
                match.player1Id, match.player2Id,
                localizedPlayerName(match.player1Id, match.name1),
                localizedPlayerName(match.player2Id, match.name2),
                match.time,
                match.score1,
                match.score2,
                "LIVE • счёт по партиям"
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
        matchTime: String,
        score1: String = "",
        score2: String = "",
        setInfo: String = ""
    ) {
        if (player1Id.isBlank() || player2Id.isBlank()) return
        returnToPage = if (currentPage == "LIVE") "LIVE" else "SCHEDULE"
        if (returnToPage == "SCHEDULE") {
            scheduleScrollY = mainScroll.scrollY
        }
        currentPage = "DETAILS"
        handler.removeCallbacks(liveRefreshRunnable)
        liveCall?.cancel()
        liveLoading = false
        detailRequestToken++
        val token = detailRequestToken

        detailPlayer1Id = player1Id
        detailPlayer2Id = player2Id
        detailName1 = name1
        detailName2 = name2
        detailH2h = emptyList()
        detailHistory1 = emptyList()
        detailHistory2 = emptyList()
        detailSelectedTab = "H2H"
        detailWins1 = 0
        detailWins2 = 0
        detailHistory1Loaded = false
        detailHistory2Loaded = false
        detailWinView1 = null
        detailWinView2 = null

        content.removeAllViews()
        val back = makeText("‹  НАЗАД К МАТЧАМ", 14f, Color.rgb(40, 145, 105), true)
        back.setPadding(dp(4), dp(8), 0, dp(14))
        back.isClickable = true
        back.setOnClickListener {
            if (returnToPage == "LIVE") openLive() else restoreSchedule()
        }
        content.addView(back)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.gravity = Gravity.CENTER
        header.setPadding(dp(12), dp(13), dp(12), dp(13))
        header.background = roundedBackground(Color.rgb(16, 35, 66), 16)

        val playerRow = LinearLayout(this)
        playerRow.orientation = LinearLayout.HORIZONTAL
        playerRow.gravity = Gravity.CENTER_VERTICAL

        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.gravity = Gravity.CENTER
        val win1 = makeText("—", 25f, Color.rgb(40, 170, 90), true)
        win1.gravity = Gravity.CENTER
        win1.tag = "detail_wins_1"
        detailWinView1 = win1
        left.addView(win1)
        val initials1 = makeText(initials(name1), 18f, Color.WHITE, true)
        initials1.gravity = Gravity.CENTER
        initials1.background = roundedBackground(Color.rgb(135, 140, 150), 40)
        initials1.setPadding(dp(12), dp(12), dp(12), dp(12))
        left.addView(initials1)
        val playerName1 = makeText(name1, 11.5f, Color.WHITE, true)
        playerName1.gravity = Gravity.CENTER
        playerName1.setPadding(0, dp(7), 0, 0)
        left.addView(playerName1)
        playerRow.addView(left, LinearLayout.LayoutParams(0, -2, 1f))

        val center = LinearLayout(this)
        center.orientation = LinearLayout.VERTICAL
        center.gravity = Gravity.CENTER
        val scoreText = if (score1.isNotBlank() && score2.isNotBlank()) "$score1 - $score2" else "VS"
        val scoreView = makeText(scoreText, 27f, Color.rgb(225, 65, 75), true)
        scoreView.gravity = Gravity.CENTER
        center.addView(scoreView)
        val matchCaption = makeText(if (setInfo.isNotBlank()) setInfo else matchTime, 12f, Color.rgb(225, 90, 95), true)
        matchCaption.gravity = Gravity.CENTER
        center.addView(matchCaption)
        playerRow.addView(center, LinearLayout.LayoutParams(0, -2, 1f))

        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        right.gravity = Gravity.CENTER
        val win2 = makeText("—", 25f, Color.rgb(55, 95, 220), true)
        win2.gravity = Gravity.CENTER
        win2.tag = "detail_wins_2"
        detailWinView2 = win2
        right.addView(win2)
        val initials2 = makeText(initials(name2), 18f, Color.WHITE, true)
        initials2.gravity = Gravity.CENTER
        initials2.background = roundedBackground(Color.rgb(135, 140, 150), 40)
        initials2.setPadding(dp(12), dp(12), dp(12), dp(12))
        right.addView(initials2)
        val playerName2 = makeText(name2, 11.5f, Color.WHITE, true)
        playerName2.gravity = Gravity.CENTER
        playerName2.setPadding(0, dp(7), 0, 0)
        right.addView(playerName2)
        playerRow.addView(right, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(playerRow)
        content.addView(header)

        val sectionTitle = makeText("Прошедшие матчи", 17f, Color.rgb(20, 42, 76), true)
        sectionTitle.gravity = Gravity.CENTER
        sectionTitle.setPadding(0, dp(20), 0, dp(12))
        content.addView(sectionTitle)

        detailTabs = LinearLayout(this)
        detailTabs!!.orientation = LinearLayout.HORIZONTAL
        detailTabs!!.gravity = Gravity.CENTER
        detailTabs!!.background = roundedBackground(Color.rgb(238, 240, 245), 30)
        detailTabs!!.setPadding(dp(3), dp(3), dp(3), dp(3))
        content.addView(detailTabs)

        addText("Загружаем историю матчей...", 13f, Color.rgb(125, 130, 140))
        renderDetailTabs()

        val request = Request.Builder()
            .url("https://tabletennis.setkacup.com/api/Players/ru/compare?player1Id=$player1Id&player2Id=$player2Id")
            .build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    if (currentPage == "DETAILS" && token == detailRequestToken) {
                        detailH2h = emptyList()
                        renderDetailContent()
                        loadDetailPlayerHistories(player1Id, player2Id, token)
                    }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                val parsed = mutableListOf<HistoryMatch>()
                try {
                    if (response.isSuccessful) {
                        val root = JSONObject(body)
                        val array = root.optJSONArray("matches") ?: JSONArray()
                        for (i in 0 until array.length()) {
                            val item = array.optJSONObject(i) ?: continue
                            parseHistoryMatch(item)?.let { parsed.add(it) }
                        }
                    }
                } catch (_: Exception) { }
                runOnUiThread {
                    if (currentPage != "DETAILS" || token != detailRequestToken) return@runOnUiThread
                    detailH2h = parsed.sortedByDescending { it.date }.take(10)
                    calculateDetailWins()
                    renderDetailContent()
                    loadDetailPlayerHistories(player1Id, player2Id, token)
                }
            }
        })
    }

    private fun loadDetailPlayerHistories(player1Id: String, player2Id: String, token: Int) {
        loadPlayerHistory(player1Id) { first ->
            if (currentPage != "DETAILS" || token != detailRequestToken) return@loadPlayerHistory
            runOnUiThread {
                if (currentPage != "DETAILS" || token != detailRequestToken) return@runOnUiThread
                detailHistory1 = first.take(20)
                detailHistory1Loaded = true
                renderDetailContent()
            }
        }
        loadPlayerHistory(player2Id) { second ->
            if (currentPage != "DETAILS" || token != detailRequestToken) return@loadPlayerHistory
            runOnUiThread {
                if (currentPage != "DETAILS" || token != detailRequestToken) return@runOnUiThread
                detailHistory2 = second.take(20)
                detailHistory2Loaded = true
                renderDetailContent()
            }
        }
    }

    private fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return parts.take(2).mapNotNull { it.firstOrNull()?.toString() }.joinToString("")
            .ifBlank { "?" }.uppercase(Locale.getDefault())
    }

    private fun calculateDetailWins() {
        var first = 0
        var second = 0
        for (m in detailH2h) {
            val winner = m.winnerId.ifBlank {
                when {
                    (m.score1.toIntOrNull() ?: 0) > (m.score2.toIntOrNull() ?: 0) -> m.player1Id
                    (m.score2.toIntOrNull() ?: 0) > (m.score1.toIntOrNull() ?: 0) -> m.player2Id
                    else -> ""
                }
            }
            if (winner == detailPlayer1Id) first++
            else if (winner == detailPlayer2Id) second++
        }
        detailWins1 = first
        detailWins2 = second
        detailWinView1?.text = first.toString()
        detailWinView2?.text = second.toString()
    }

    private fun renderDetailTabs() {
        val tabs = detailTabs ?: return
        tabs.removeAllViews()
        val definitions = listOf(
            Triple("PLAYER1", initials(detailName1), 1f),
            Triple("H2H", "H2H", 1f),
            Triple("PLAYER2", initials(detailName2), 1f)
        )
        for ((key, label, weight) in definitions) {
            val selected = detailSelectedTab == key
            val tab = TextView(this)
            tab.text = label
            tab.textSize = if (key == "H2H") 12f else 13f
            tab.gravity = Gravity.CENTER
            tab.setTypeface(null, Typeface.BOLD)
            tab.setTextColor(if (selected) Color.WHITE else Color.rgb(65, 70, 80))
            tab.background = roundedBackground(
                if (selected) Color.rgb(35, 112, 235) else Color.TRANSPARENT,
                22
            )
            tabs.addView(tab, LinearLayout.LayoutParams(0, dp(40), weight))
            tab.setOnClickListener {
                detailSelectedTab = key
                renderDetailTabs()
                renderDetailContent()
            }
        }
    }

    private fun renderDetailContent() {
        // Keep the match header and segmented tabs; replace only the dynamic history area.
        val tabs = detailTabs ?: return
        val tabIndex = content.indexOfChild(tabs)
        if (tabIndex < 0) return
        while (content.childCount > tabIndex + 1) content.removeViewAt(tabIndex + 1)

        val title = when (detailSelectedTab) {
            "PLAYER1" -> "${detailName1} — последние 20 матчей"
            "PLAYER2" -> "${detailName2} — последние 20 матчей"
            else -> "Матчи между собой • последние 10"
        }
        val heading = makeText(title, 14f, Color.rgb(20, 42, 76), true)
        heading.gravity = Gravity.CENTER
        heading.setPadding(0, dp(18), 0, dp(12))
        content.addView(heading)

        val matches = when (detailSelectedTab) {
            "PLAYER1" -> detailHistory1
            "PLAYER2" -> detailHistory2
            else -> detailH2h
        }
        val isLoaded = when (detailSelectedTab) {
            "PLAYER1" -> detailHistory1Loaded
            "PLAYER2" -> detailHistory2Loaded
            else -> true
        }
        if (matches.isEmpty()) {
            addEmptyMessage(if (isLoaded) "Матчи не найдены." else "Загружаем матчи...")
        } else {
            matches.forEach { addHistoryCard(it) }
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
        val date = makeText(formatDate(match.date), 11f, Color.rgb(125, 130, 140), true)
        card.addView(date)

        // В H2H отмечаем победителя значком W. В истории конкретного игрока
        // отмечаем только его результат: W при победе или L при поражении.
        val winnerId = historyWinnerId(match)
        val trackedPlayerId = when (detailSelectedTab) {
            "PLAYER1" -> detailPlayer1Id
            "PLAYER2" -> detailPlayer2Id
            else -> ""
        }
        val resultBadge = when {
            detailSelectedTab == "H2H" && winnerId == match.player1Id -> "W"
            detailSelectedTab == "H2H" && winnerId == match.player2Id -> "W"
            trackedPlayerId == match.player1Id && winnerId == match.player1Id -> "W"
            trackedPlayerId == match.player1Id && winnerId.isNotBlank() -> "L"
            trackedPlayerId == match.player2Id && winnerId == match.player2Id -> "W"
            trackedPlayerId == match.player2Id && winnerId.isNotBlank() -> "L"
            else -> ""
        }
        val badgeColor = if (resultBadge == "W") Color.rgb(35, 170, 95) else Color.rgb(220, 65, 75)

        val scoreRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val leftSide = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val rightSide = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val name1 = makeText(match.name1, 11.5f, Color.rgb(25, 43, 70), true)
        name1.maxLines = 2
        name1.setPadding(0, dp(5), 0, dp(5))
        val name2 = makeText(match.name2, 11.5f, Color.rgb(25, 43, 70), true)
        name2.maxLines = 2
        name2.setPadding(0, dp(5), 0, dp(5))

        // Позиция W соответствует стороне победителя: перед именем первого,
        // после имени второго. В индивидуальной истории L/W стоит рядом
        // только с именем игрока, чья история открыта.
        if (resultBadge.isNotBlank() &&
            (detailSelectedTab == "H2H" && winnerId == match.player1Id ||
             detailSelectedTab != "H2H" && trackedPlayerId == match.player1Id)) {
            leftSide.addView(createHistoryBadge(resultBadge, badgeColor))
        }
        leftSide.addView(name1, LinearLayout.LayoutParams(0, -2, 1f))

        val score = makeText("${match.score1} : ${match.score2}", 12f, Color.rgb(20, 42, 76), true)
        score.gravity = Gravity.CENTER
        score.setPadding(dp(5), 0, dp(5), 0)

        rightSide.addView(name2, LinearLayout.LayoutParams(0, -2, 1f))
        if (resultBadge.isNotBlank() &&
            (detailSelectedTab == "H2H" && winnerId == match.player2Id ||
             detailSelectedTab != "H2H" && trackedPlayerId == match.player2Id)) {
            rightSide.addView(createHistoryBadge(resultBadge, badgeColor))
        }

        scoreRow.addView(leftSide, LinearLayout.LayoutParams(0, -2, 1f))
        scoreRow.addView(score, LinearLayout.LayoutParams(-2, -2))
        scoreRow.addView(rightSide, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(scoreRow)

        if (match.sets.isNotEmpty()) {
            val sets = makeText("Партии: ${match.sets.joinToString("   ")}", 10.5f, Color.rgb(110, 125, 145))
            card.addView(sets)
        }
        content.addView(card)
    }

    private fun historyWinnerId(match: HistoryMatch): String {
        if (match.winnerId.isNotBlank()) return match.winnerId
        val score1 = match.score1.toIntOrNull() ?: 0
        val score2 = match.score2.toIntOrNull() ?: 0
        return when {
            score1 > score2 -> match.player1Id
            score2 > score1 -> match.player2Id
            else -> ""
        }
    }

    private fun createHistoryBadge(value: String, color: Int): TextView {
        return makeText(value, 10f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = roundedBackground(color, 5)
            setPadding(dp(6), dp(3), dp(6), dp(3))
            val params = LinearLayout.LayoutParams(-2, -2)
            params.marginEnd = dp(5)
            params.marginStart = dp(5)
            layoutParams = params
        }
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
        card.setPadding(dp(12), dp(10), dp(12), dp(10))
        card.background = roundedBackground(
            Color.WHITE,
            13
        ).apply { setStroke(dp(1), Color.rgb(229, 235, 243)) }
        card.elevation = dp(1).toFloat()

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = dp(8)

        card.layoutParams = params
        return card
    }

    private fun addPlayerName(card: LinearLayout, name: String) {
        val player = makeText(
            name,
            14f,
            Color.rgb(25, 43, 70),
            true
        )
        player.setPadding(0, dp(7), 0, dp(2))
        card.addView(player)
    }

    private fun addEmptyMessage(message: String) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(dp(18), dp(25), dp(18), dp(25))
        box.background = roundedBackground(
            Color.WHITE,
            16
        )

        val text = makeText(
            message,
            15f,
            Color.rgb(95, 100, 110)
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
        color: Int = Color.rgb(45, 48, 55),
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
