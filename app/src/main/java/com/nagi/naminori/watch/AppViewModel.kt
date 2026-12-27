package com.nagi.naminori.watch

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

enum class Screen { LOADING, SETUP, HOME, REVIEW, DONE, DECKS }

data class UiState(
    val screen: Screen = Screen.LOADING,
    val home: HomeData? = null,
    val homeLoading: Boolean = false,
    val error: String? = null,
    val tokenError: String? = null,
    val queue: List<Card> = emptyList(),
    val index: Int = 0,
    val revealed: Boolean = false,
    val answered: Int = 0,
    val intervalsUntil: String? = null,
    val queueLoading: Boolean = false,
    val pending: Int = 0,
    val canCancelToken: Boolean = false,
    val heat: Map<LocalDate, Int>? = null,
    val deckId: String? = null,
    val deckName: String? = null,
    val deckDue: Map<String, Int> = emptyMap(),
    val dueTotal: Int? = null,
    val deckDueLoading: Boolean = false,
    val audioPlaying: String? = null,
    val audioAutoplay: Boolean = true,
    val audioVoice: Float = 1f,
    val audioMedia: Float = 1f,
    val review: ReviewPrefs = ReviewPrefs(),
    val offline: OfflineUi = OfflineUi(),
    val homeOffline: Boolean = false,   // home numbers come from the saved offline deck (no network)
    val localSession: Boolean = false  // the current review session uses the saved offline deck
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val flushMutex = Mutex()
    private var token: String = ""
    private var session = 0
    private var shownAt = 0L
    private var pendingTokenError: String? = null
    private val answeredKeys = mutableSetOf<String>()
    private val relearnCounts = HashMap<String, Int>() // offline session: how often «Снова» returned a card
    private var offlineJob: Job? = null

    // Queue fetched ahead of time, so that "Повторять" opens the first card at once.
    private var prefetch: QueueResult? = null
    private var prefetchAt = 0L
    private var prefetchDeck: String? = null
    private var prefetching = false
    private var heatLoading = false
    private var audioPrefsLoaded = false
    private val audio = AudioPlayer(app).also { p ->
        p.onState = { key -> _state.update { it.copy(audioPlaying = key) } }
    }

    private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == Store.KEY_TOKEN) onTokenChanged()
    }

    init {
        Store.prefs(app).registerOnSharedPreferenceChangeListener(prefsListener)
        val t = Store.getToken(app)
        token = t
        val pending = Store.pendingCount(app)
        if (t.isBlank()) {
            _state.value = UiState(screen = Screen.SETUP, pending = pending, review = Store.getReviewPrefs(app))
        } else {
            _state.value = UiState(
                screen = Screen.HOME,
                homeLoading = true,
                pending = pending,
                deckId = Store.getDeckId(app),
                deckName = Store.getDeckName(app),
                review = Store.getReviewPrefs(app)
            )
            loadHome()
            flushPending()
            loadAudioPrefs(t)
        }
        loadOfflineInfo()
    }

    override fun onCleared() {
        audio.release()
        Store.prefs(getApplication()).unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onCleared()
    }

    fun onResume() {
        if (token.isBlank()) return
        flushPending()
        val s = _state.value
        if (s.screen == Screen.HOME && (s.home == null || !s.homeLoading)) loadHome(silent = s.home != null)
        if (s.screen == Screen.HOME) triggerPrefetch()
        if (s.screen == Screen.DECKS && s.deckDue.isEmpty() && s.dueTotal == null) loadDeckDues(token)
    }

    private fun onTokenChanged() {
        val t = Store.getToken(getApplication())
        if (t == token) return
        token = t
        session++
        answeredKeys.clear()
        invalidatePrefetch()
        audio.stop()
        audioPrefsLoaded = false
        offlineJob?.cancel()
        offlineJob = null
        Store.setDeck(getApplication(), null, null)
        val pending = Store.pendingCount(getApplication())
        if (t.isBlank()) {
            _state.value = UiState(screen = Screen.SETUP, tokenError = pendingTokenError, pending = pending, review = Store.getReviewPrefs(getApplication()))
            syncTile()
        } else {
            pendingTokenError = null
            _state.value = UiState(screen = Screen.HOME, homeLoading = true, pending = pending, review = Store.getReviewPrefs(getApplication()))
            loadHome()
            flushPending()
            loadAudioPrefs(t)
        }
        loadOfflineInfo()
    }

    fun submitToken(raw: String) {
        val t = raw.trim()
        if (t.isBlank()) return
        pendingTokenError = null
        if (t == token) {
            if (_state.value.screen == Screen.SETUP && _state.value.canCancelToken) backFromToken()
            return
        }
        Store.setToken(getApplication(), t)
        onTokenChanged()
    }

    /** Open the token screen for editing without forgetting the saved token. */
    fun openTokenScreen() {
        if (token.isBlank()) return
        _state.update { it.copy(screen = Screen.SETUP, tokenError = null, canCancelToken = true) }
    }

    fun backFromToken() {
        if (token.isBlank()) return
        _state.update { it.copy(screen = Screen.HOME, canCancelToken = false, tokenError = null) }
        loadHome(silent = _state.value.home != null)
    }

    fun logout() {
        session++
        Store.clearToken(getApplication())
        onTokenChanged()
    }

    fun refresh() {
        invalidatePrefetch()
        loadHome(silent = _state.value.home != null)
        flushPending()
        if (_state.value.screen == Screen.DECKS) loadDeckDues(token)
    }

    // ------------------------------------------------------------ Decks

    fun openDecks() {
        if (token.isBlank()) return
        _state.update { it.copy(screen = Screen.DECKS) }
        loadDeckDues(token)
    }

    fun closeDecks() {
        if (_state.value.screen != Screen.DECKS) return
        _state.update { it.copy(screen = Screen.HOME) }
    }

    /** Pick a deck for review; null means all decks. Counts for the chosen deck are reloaded. */
    fun selectDeck(id: String?, name: String?) {
        Store.setDeck(getApplication(), id, name)
        _state.update {
            it.copy(
                deckId = id,
                deckName = name,
                screen = Screen.HOME,
                homeOffline = false,
                offline = OfflineUi(deckId = OfflineStore.key(id))
            )
        }
        loadOfflineInfo()
        syncTile()
        invalidatePrefetch()
        triggerPrefetch()
        val t = token
        if (t.isNotBlank()) loadSelectedDue(t)
    }

    private fun loadSelectedDue(t: String) {
        val id = _state.value.deckId ?: return
        viewModelScope.launch {
            try {
                val due = withContext(Dispatchers.IO) { NaminoriApi.fetchDue(t, id) }
                if (t != token || _state.value.deckId != id) return@launch
                _state.update { it.copy(deckDue = it.deckDue + (id to due)) }
                syncTile()
            } catch (e: IOException) {
                if (t != token || _state.value.deckId != id) return@launch
                val raw = _state.value.home?.decks?.firstOrNull { it.id == id }?.dueTotal ?: return@launch
                _state.update { it.copy(deckDue = it.deckDue + (id to raw)) }
                syncTile()
            }
        }
    }

    /** Exact "due now" numbers for the deck list: all decks and every deck with its subdecks. */
    private fun loadDeckDues(t: String) {
        if (t.isBlank() || _state.value.deckDueLoading) return
        val decks = _state.value.home?.decks.orEmpty()
        _state.update { it.copy(deckDueLoading = true) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val all = async<Int?> { runCatching { NaminoriApi.fetchDue(t, null) }.getOrNull() }
                        val jobs = decks.map { d ->
                            async<Pair<String, Int>> {
                                d.id to (runCatching { NaminoriApi.fetchDue(t, d.id) }.getOrNull() ?: d.dueTotal)
                            }
                        }
                        all.await() to jobs.awaitAll().toMap()
                    }
                }
                if (t != token) return@launch
                val (all, map) = result
                _state.update {
                    it.copy(
                        deckDue = map,
                        dueTotal = all ?: it.home?.remainingTotal,
                        deckDueLoading = false
                    )
                }
                syncTile()
            } catch (e: Exception) {
                if (t == token) _state.update { it.copy(deckDueLoading = false) }
            }
        }
    }

    // ------------------------------------------------------------ Home data

    private fun loadHome(silent: Boolean = false) {
        val t = token
        if (t.isBlank()) return
        _state.update { it.copy(homeLoading = true, error = if (silent) it.error else null) }
        viewModelScope.launch {
            try {
                val home = withContext(Dispatchers.IO) { NaminoriApi.fetchHome(t) }
                if (t != token) return@launch
                val sel = _state.value.deckId
                val selOk = sel != null && home.decks.any { it.id == sel }
                if (sel != null && !selOk) {
                    Store.setDeck(getApplication(), null, null)
                    invalidatePrefetch()
                    _state.update { it.copy(deckId = null, deckName = null) }
                }
                _state.update { it.copy(home = home, homeLoading = false, error = null, homeOffline = false) }
                syncTile()
                val st = _state.value
                if (st.screen == Screen.HOME || st.screen == Screen.DECKS ||
                    (st.screen == Screen.DONE && home.remainingTotal > 0)
                ) triggerPrefetch()
                loadHeat(t)
                loadAudioPrefs(t)
                if (st.screen == Screen.DECKS) loadDeckDues(t) else loadSelectedDue(t)
            } catch (e: ApiException) {
                if (t != token) return@launch
                if (e.isAuth) {
                    pendingTokenError = "Токен не подошёл"
                    Store.clearToken(getApplication())
                } else {
                    _state.update { it.copy(homeLoading = false, error = "Ошибка сервера (${e.status})") }
                }
            } catch (e: IOException) {
                if (t != token) return@launch
                // No network: if the deck is saved for offline, show it instead of an error.
                val key = offlineKey()
                val app = getApplication<Application>()
                val meta = withContext(Dispatchers.IO) { OfflineStore.readMeta(app, key) }
                if (meta != null) {
                    val done = withContext(Dispatchers.IO) { OfflineStore.doneCount(app, key) }
                    val remaining = (meta.cards - done).coerceAtLeast(0)
                    _state.update { st ->
                        val base = st.home ?: HomeData()
                        st.copy(
                            home = base.copy(remainingTotal = remaining, remainingVocab = remaining, remainingGrammar = 0),
                            homeLoading = false,
                            error = null,
                            homeOffline = true,
                            offline = if (st.offline.deckId == key) st.offline.copy(meta = meta) else OfflineUi(deckId = key, meta = meta)
                        )
                    }
                    syncTile()
                    return@launch
                }
                _state.update {
                    it.copy(
                        homeLoading = false,
                        homeOffline = false,
                        error = if (it.home == null) "Нет сети" else it.error
                    )
                }
            }
        }
    }

    /** Heatmap data (cards per day) is optional: the app works without it. */
    private fun loadHeat(t: String) {
        if (heatLoading) return
        heatLoading = true
        viewModelScope.launch {
            try {
                val days = withContext(Dispatchers.IO) { NaminoriApi.fetchDayCards(t, 365) }
                if (t == token) _state.update { it.copy(heat = days) }
            } catch (e: IOException) {
                if (t == token && _state.value.heat == null) _state.update { it.copy(heat = emptyMap()) }
            } finally {
                heatLoading = false
            }
        }
    }

    // ------------------------------------------------------------ Sound

    /** Account sound settings (autoplay, mixer) are optional: defaults stay when the call fails. */
    private fun loadAudioPrefs(t: String) {
        if (t.isBlank() || audioPrefsLoaded) return
        audioPrefsLoaded = true
        viewModelScope.launch {
            try {
                val p = withContext(Dispatchers.IO) { NaminoriApi.fetchAudioPrefs(t) }
                if (t != token) return@launch
                _state.update {
                    it.copy(audioAutoplay = p.autoplay, audioVoice = p.voice, audioMedia = p.media)
                }
            } catch (e: Exception) {
                if (t == token) audioPrefsLoaded = false
            }
        }
    }

    /**
     * Autoplay when the answer appears. The front side never plays or generates sound:
     * the question is a hint, only the revealed answer is voiced.
     */
    fun autoplayCardAudio() {
        val s = _state.value
        if (s.screen != Screen.REVIEW || !s.revealed || !s.audioAutoplay) return
        val card = s.queue.getOrNull(s.index) ?: return
        val clip = CardAudio.backClip(card)
        if (clip == null) {
            audio.stop()
            return
        }
        val vol = if (clip.speech) s.audioVoice else s.audioMedia
        if (vol <= 0.01f || token.isBlank()) return
        audio.play(clip, token, vol)
    }

    /** Speaker button: play the answer sound again (only on the revealed answer side). */
    fun replayCardAudio() {
        val s = _state.value
        if (s.screen != Screen.REVIEW || !s.revealed) return
        val card = s.queue.getOrNull(s.index) ?: return
        val clip = CardAudio.backClip(card) ?: return
        val vol = if (clip.speech) s.audioVoice else s.audioMedia
        if (vol <= 0.01f || token.isBlank()) return
        audio.play(clip, token, vol)
    }

    /** Review screen appearance: font size, bold, furigana and the answer blocks. */
    fun updateReviewPrefs(p: ReviewPrefs) {
        val c = p.copy(textScale = (Math.round(p.textScale * 20f) / 20f).coerceIn(0.8f, 1.5f))
        Store.setReviewPrefs(getApplication(), c)
        _state.update { it.copy(review = c) }
    }

    fun stopAudio() {
        audio.stop()
    }

    // ------------------------------------------------------------ Offline deck

    private fun offlineKey(deckId: String? = _state.value.deckId): String = OfflineStore.key(deckId)

    /** Reads the saved offline deck info (meta.json) for the selected deck. */
    private fun loadOfflineInfo() {
        val key = offlineKey()
        val app = getApplication<Application>()
        viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) { OfflineStore.readMeta(app, key) }
            _state.update { st ->
                if (offlineKey(st.deckId) != key) st
                else if (st.offline.deckId == key && st.offline.syncing) st.copy(offline = st.offline.copy(meta = meta))
                else st.copy(offline = OfflineUi(deckId = key, meta = meta))
            }
            if (_state.value.homeOffline) syncTile()
        }
    }

    /** Download the selected deck (cards, photos, recorded audio) to the watch for offline review. */
    fun syncOffline(manual: Boolean = true) {
        val t = token
        if (t.isBlank()) return
        if (offlineJob?.isActive == true) return
        val s = _state.value
        val app = getApplication<Application>()
        val key = offlineKey(s.deckId)
        val deckId = s.deckId
        val deckName = s.deckName ?: "Все колоды"
        _state.update {
            it.copy(
                offline = OfflineUi(
                    deckId = key,
                    meta = it.offline.meta.takeIf { m -> it.offline.deckId == key && m != null },
                    syncing = true
                )
            )
        }
        offlineJob = viewModelScope.launch {
            try {
                val meta = withContext(Dispatchers.IO) {
                    OfflineSyncer(app, t, deckId, deckName).run { cards, cardsTotal, media, mediaTotal, bytes ->
                        _state.update { st ->
                            if (st.offline.deckId != key) st
                            else st.copy(
                                offline = st.offline.copy(
                                    cards = cards,
                                    cardsTotal = cardsTotal,
                                    media = media,
                                    mediaTotal = mediaTotal,
                                    bytes = bytes
                                )
                            )
                        }
                    }
                }
                _state.update { st ->
                    if (st.offline.deckId != key) st
                    else st.copy(offline = OfflineUi(deckId = key, meta = meta))
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    _state.update { st ->
                        if (st.offline.deckId != key) st
                        else st.copy(offline = st.offline.copy(syncing = false))
                    }
                    withContext(Dispatchers.IO) { OfflineStore.deleteTmp(app, key) }
                }
                throw e
            } catch (e: ApiException) {
                if (e.isAuth) {
                    pendingTokenError = "Токен не подошёл"
                    Store.clearToken(app)
                    return@launch
                }
                _state.update { st ->
                    if (st.offline.deckId != key) st
                    else st.copy(offline = st.offline.copy(syncing = false, error = if (manual) "Ошибка сервера (${e.status})" else null))
                }
            } catch (e: IOException) {
                _state.update { st ->
                    if (st.offline.deckId != key) st
                    else st.copy(offline = st.offline.copy(syncing = false, error = if (manual) "Нет сети" else null))
                }
            } catch (e: Exception) {
                _state.update { st ->
                    if (st.offline.deckId != key) st
                    else st.copy(offline = st.offline.copy(syncing = false, error = if (manual) "Не удалось сохранить колоду" else null))
                }
            }
        }
    }

    fun cancelOfflineSync() {
        offlineJob?.cancel()
        offlineJob = null
        val app = getApplication<Application>()
        val key = offlineKey()
        val meta = _state.value.offline.meta.takeIf { _state.value.offline.deckId == key }
        _state.update { it.copy(offline = OfflineUi(deckId = key, meta = meta)) }
        viewModelScope.launch { withContext(Dispatchers.IO) { OfflineStore.deleteTmp(app, key) } }
    }

    fun deleteOffline() {
        val app = getApplication<Application>()
        val key = offlineKey()
        offlineJob?.cancel()
        offlineJob = null
        _state.update { it.copy(offline = OfflineUi(deckId = key)) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { OfflineStore.delete(app, key) }
            if (offlineKey() == key) {
                _state.update { it.copy(offline = OfflineUi(deckId = key)) }
                syncTile()
                if (_state.value.homeOffline) loadHome(silent = true)
            }
        }
    }

    /** Next cards of the saved deck, skipping answered cards, unsent reviews and [exclude]. */
    private suspend fun localBatch(deckId: String?, limit: Int = 50, exclude: Set<String> = emptySet()): QueueResult? =
        withContext(Dispatchers.IO) {
            val app = getApplication<Application>()
            val key = OfflineStore.key(deckId)
            val skip = exclude + OfflineStore.done(app, key) + Store.pendingKeys(app)
            val items = OfflineStore.readCards(app, key, limit, skip) ?: return@withContext null
            QueueResult(items, null)
        }

    // ------------------------------------------------------------ Watch tile

    /** Tile button "Повторять": open the selected deck's review at once. */
    fun requestQuickReview() {
        if (token.isBlank() || _state.value.screen == Screen.REVIEW) return
        startReview()
    }

    /** Keep the watch tile in sync: due cards of the selected deck (or all decks) and the deck name. */
    private fun syncTile() {
        val app = getApplication<Application>()
        if (token.isBlank()) {
            if (Store.setTile(app, null, "")) NaminoriTileService.requestUpdate(app)
            return
        }
        val s = _state.value
        val home = s.home ?: return
        val id = s.deckId
        val due: Int
        val label: String
        if (id != null) {
            due = s.deckDue[id] ?: home.decks.firstOrNull { it.id == id }?.dueTotal
                ?: if (s.homeOffline) home.remainingTotal else return
            label = s.deckName ?: home.decks.firstOrNull { it.id == id }?.name ?: ""
        } else {
            due = s.dueTotal ?: home.remainingTotal
            label = "Все колоды"
        }
        if (Store.setTile(app, due, label)) NaminoriTileService.requestUpdate(app)
    }

    // ------------------------------------------------------------ Queue

    private fun invalidatePrefetch() {
        prefetch = null
        prefetchAt = 0L
        prefetchDeck = null
    }

    private fun triggerPrefetch() {
        val t = token
        if (t.isBlank() || prefetching) return
        if (_state.value.homeOffline) return
        val deckId = _state.value.deckId
        val now = SystemClock.elapsedRealtime()
        val p = prefetch
        if (p != null && prefetchDeck == deckId && now - prefetchAt < PREFETCH_TTL_MS) return
        prefetching = true
        val mySession = session
        viewModelScope.launch {
            var ok = false
            try {
                val batch = loadBatch(t, deckId)
                ok = true
                val st = _state.value
                if (t == token && mySession == session && st.deckId == deckId &&
                    (st.screen == Screen.HOME || st.screen == Screen.DECKS ||
                        (st.screen == Screen.DONE && (st.home?.remainingTotal ?: 0) > 0))
                ) {
                    prefetch = batch
                    prefetchAt = SystemClock.elapsedRealtime()
                    prefetchDeck = deckId
                }
            } catch (e: Exception) {
                // Best effort: the real load reports errors to the user.
            } finally {
                prefetching = false
                val st = _state.value
                if (ok && prefetch == null && t == token && st.screen == Screen.HOME &&
                    (mySession != session || st.deckId != deckId)
                ) {
                    triggerPrefetch()
                }
            }
        }
    }

    private suspend fun obtainBatch(t: String, deckId: String?): QueueResult {
        val p = prefetch
        if (p != null && prefetchDeck == deckId && SystemClock.elapsedRealtime() - prefetchAt < PREFETCH_TTL_MS) {
            prefetch = null
            prefetchAt = 0L
            prefetchDeck = null
            return p
        }
        invalidatePrefetch()
        return loadBatch(t, deckId)
    }

    private suspend fun loadBatch(t: String, deckId: String?): QueueResult = withContext(Dispatchers.IO) {
        val vocab = NaminoriApi.fetchVocabQueue(t, 50, deckId)
        // Grammar has no decks in Naminori: it comes only in the all-decks queue.
        val grammar = if (deckId == null) {
            try {
                NaminoriApi.fetchGrammarQueue(t, 25)
            } catch (e: ApiException) {
                if (e.isAuth) throw e
                QueueResult(emptyList(), null)
            } catch (e: IOException) {
                QueueResult(emptyList(), null)
            }
        } else {
            QueueResult(emptyList(), null)
        }
        QueueResult(vocab.items + grammar.items, vocab.intervalsUntil ?: grammar.intervalsUntil)
    }

    fun startReview() {
        val t = token
        if (t.isBlank()) return
        val s = _state.value
        if (s.queueLoading || s.screen == Screen.REVIEW) return
        val deckId = s.deckId
        answeredKeys.clear()
        relearnCounts.clear()
        val mySession = ++session
        val offlineHome = s.homeOffline
        _state.update { it.copy(queueLoading = true, error = null) }
        viewModelScope.launch {
            if (!offlineHome) flushPendingSync(t)
            try {
                var local = offlineHome
                val batch: QueueResult = if (offlineHome) {
                    localBatch(deckId, 50) ?: QueueResult(emptyList(), null)
                } else {
                    try {
                        obtainBatch(t, deckId)
                    } catch (e: IOException) {
                        if (e is ApiException && e.isAuth) throw e
                        val lb = localBatch(deckId, 50)
                        if (lb != null) {
                            local = true
                            lb
                        } else throw e
                    }
                }
                if (t != token || mySession != session) return@launch
                val pendingKeys = Store.pendingKeys(getApplication())
                val items = batch.items.filter { it.key !in pendingKeys }
                if (items.isEmpty()) {
                    _state.update { it.enterDone(answered = 0, intervals = batch.intervalsUntil) }
                    loadHome(silent = true)
                } else {
                    shownAt = SystemClock.elapsedRealtime()
                    _state.update {
                        it.copy(
                            queueLoading = false,
                            screen = Screen.REVIEW,
                            queue = items,
                            index = 0,
                            revealed = false,
                            answered = 0,
                            intervalsUntil = batch.intervalsUntil,
                            localSession = local
                        )
                    }
                }
            } catch (e: ApiException) {
                if (t != token) return@launch
                if (e.isAuth) {
                    pendingTokenError = "Токен не подошёл"
                    Store.clearToken(getApplication())
                } else {
                    _state.update { it.copy(queueLoading = false, error = "Не удалось загрузить карточки (${e.status})") }
                }
            } catch (e: IOException) {
                if (t != token || mySession != session) return@launch
                _state.update { it.copy(queueLoading = false, error = "Нет сети") }
            }
        }
    }

    fun reveal() {
        if (_state.value.screen == Screen.REVIEW && !_state.value.revealed) {
            _state.update { it.copy(revealed = true) }
        }
    }

    fun grade(rating: Int) {
        val s = _state.value
        if (s.screen != Screen.REVIEW || !s.revealed) return
        val card = s.queue.getOrNull(s.index) ?: return
        val t = token
        if (t.isBlank()) return

        val elapsed = (SystemClock.elapsedRealtime() - shownAt).coerceIn(0L, 1_800_000L)
        val review = PendingReview(
            cardId = card.cardId,
            ghostId = card.ghostId,
            exampleId = card.exampleId,
            rating = rating,
            reviewedAt = Instant.now().toString(),
            elapsedMs = elapsed
        )
        answeredKeys += card.key
        Store.addPending(getApplication(), review)
        card.cardId?.let { cid ->
            val key = offlineKey(s.deckId)
            val off = _state.value.offline
            if (off.deckId == key && off.meta != null) {
                OfflineStore.addDone(getApplication(), key, cid)
                if (s.localSession) OfflineStore.addOfflineMark(getApplication(), key, cid)
            }
        }
        shownAt = SystemClock.elapsedRealtime()

        // Offline: «Снова» returns the card later in the same session (up to 2 times).
        var queue = s.queue
        if (s.localSession && rating <= 2) {
            val used = relearnCounts[card.key] ?: 0
            if (used < 2) {
                relearnCounts[card.key] = used + 1
                val at = minOf(s.index + 6, queue.size)
                queue = queue.toMutableList().also { it.add(at, card) }
            }
        }
        val nextIndex = s.index + 1
        val nextAnswered = s.answered + 1
        if (nextIndex < queue.size) {
            _state.update {
                it.copy(
                    queue = queue,
                    index = nextIndex,
                    revealed = false,
                    answered = nextAnswered,
                    pending = Store.pendingCount(getApplication())
                )
            }
            flushPending()
            return
        }

        // The batch is finished: fetch the next one (or finish the session).
        val mySession = session
        val deckId = s.deckId
        val wasLocal = s.localSession
        _state.update {
            it.copy(
                index = nextIndex,
                revealed = false,
                answered = nextAnswered,
                queueLoading = true,
                pending = Store.pendingCount(getApplication())
            )
        }
        viewModelScope.launch {
            if (wasLocal) {
                val lb = localBatch(deckId, 50, answeredKeys)
                if (mySession != session) return@launch
                val items = lb?.items.orEmpty()
                if (items.isEmpty()) {
                    _state.update { it.enterDone() }
                    loadHome(silent = true)
                } else {
                    shownAt = SystemClock.elapsedRealtime()
                    _state.update {
                        it.copy(queueLoading = false, queue = items, index = 0, revealed = false, intervalsUntil = lb?.intervalsUntil)
                    }
                }
                return@launch
            }
            flushPendingSync(t)
            try {
                val batch = loadBatch(t, deckId)
                if (t != token || mySession != session) return@launch
                val pendingKeys = Store.pendingKeys(getApplication())
                val items = batch.items.filter { it.key !in answeredKeys && it.key !in pendingKeys }
                if (items.isEmpty()) {
                    _state.update { it.enterDone() }
                    loadHome(silent = true)
                } else {
                    shownAt = SystemClock.elapsedRealtime()
                    _state.update {
                        it.copy(queueLoading = false, queue = items, index = 0, revealed = false, intervalsUntil = batch.intervalsUntil)
                    }
                }
            } catch (e: ApiException) {
                if (t != token || mySession != session) return@launch
                if (e.isAuth) {
                    pendingTokenError = "Токен не подошёл"
                    Store.clearToken(getApplication())
                } else {
                    continueLocal(deckId, mySession)
                }
            } catch (e: IOException) {
                if (t != token || mySession != session) return@launch
                continueLocal(deckId, mySession)
            }
        }
    }

    /** The network is gone: continue the session from the saved offline deck, or finish it. */
    private suspend fun continueLocal(deckId: String?, mySession: Int) {
        val lb = localBatch(deckId, 50, answeredKeys)
        if (mySession != session) return
        val items = lb?.items.orEmpty()
        if (items.isNotEmpty()) {
            shownAt = SystemClock.elapsedRealtime()
            _state.update {
                it.copy(queueLoading = false, queue = items, index = 0, revealed = false, localSession = true)
            }
        } else {
            _state.update { it.enterDone() }
            loadHome(silent = true)
        }
    }

    fun closeReview() {
        session++
        invalidatePrefetch()
        audio.stop()
        _state.update {
            it.copy(
                screen = if (token.isBlank()) Screen.SETUP else Screen.HOME,
                queue = emptyList(),
                index = 0,
                revealed = false,
                queueLoading = false,
                audioPlaying = null,
                localSession = false
            )
        }
        if (token.isNotBlank()) {
            flushPending()
            loadHome(silent = true)
            triggerPrefetch()
        }
    }

    fun backToHome() {
        session++
        invalidatePrefetch()
        audio.stop()
        _state.update {
            it.copy(
                screen = if (token.isBlank()) Screen.SETUP else Screen.HOME,
                queue = emptyList(),
                index = 0,
                revealed = false,
                queueLoading = false,
                audioPlaying = null,
                localSession = false
            )
        }
        if (token.isNotBlank()) {
            flushPending()
            loadHome(silent = true)
            triggerPrefetch()
        }
    }

    /** Debug only: open the answer of a card from the saved offline deck at once (layout checks). */
    fun debugShowCard(word: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val card = withContext(Dispatchers.IO) {
                val off = java.io.File(app.filesDir, "offline")
                for (dir in off.listFiles().orEmpty()) {
                    val f = OfflineStore.cardsFile(app, dir.name)
                    if (!f.exists()) continue
                    var found: Card? = null
                    f.bufferedReader(Charsets.UTF_8).use { r ->
                        while (found == null) {
                            val line = r.readLine() ?: break
                            val tab = line.indexOf('\t')
                            if (tab <= 0 || !line.contains(word)) continue
                            val o = try {
                                org.json.JSONObject(line.substring(tab + 1))
                            } catch (e: Exception) {
                                continue
                            }
                            if (o.str("front") == word) found = NaminoriApi.parseCard(o)
                        }
                    }
                    if (found != null) return@withContext found
                }
                null
            }
            if (card != null) {
                session++
                shownAt = SystemClock.elapsedRealtime()
                _state.update {
                    it.copy(
                        screen = Screen.REVIEW,
                        queue = listOf(card),
                        index = 0,
                        revealed = true,
                        answered = 0,
                        queueLoading = false,
                        localSession = true
                    )
                }
            }
        }
    }

    /** Debug only: open the summary screen without going through the whole queue. */
    fun debugShowDone() {
        session++
        invalidatePrefetch()
        _state.update { it.enterDone(answered = 20) }
    }

    /** Enter the summary screen; the selected deck's count is reloaded from the server. */
    private fun UiState.enterDone(answered: Int = this.answered, intervals: String? = this.intervalsUntil): UiState {
        val id = deckId
        audio.stop()
        return copy(
            queueLoading = false,
            screen = Screen.DONE,
            queue = emptyList(),
            index = 0,
            revealed = false,
            answered = answered,
            intervalsUntil = intervals,
            deckDue = if (id != null) deckDue - id else deckDue,
            audioPlaying = null,
            localSession = false
        )
    }

    fun flushPending() {
        val t = token
        if (t.isBlank()) return
        viewModelScope.launch { flushPendingSync(t) }
    }

    private suspend fun flushPendingSync(t: String) = flushMutex.withLock {
        val app = getApplication<Application>()
        val list = Store.getPending(app)
        if (list.isEmpty()) {
            _state.update { it.copy(pending = 0) }
            return@withLock
        }
        var pushed = 0
        for (p in list) {
            if (t != token) return@withLock
            try {
                withContext(Dispatchers.IO) { NaminoriApi.postReview(t, p) }
                Store.removePending(app, p)
                pushed++
            } catch (e: ApiException) {
                when {
                    e.isAuth -> {
                        pendingTokenError = "Токен не подошёл"
                        Store.clearToken(app)
                        return@withLock
                    }
                    e.isTemporary -> return@withLock
                    e.isOutOfRange -> {
                        // Too old for the server window: clamp to "now - 60 h" and retry once.
                        val clamped = p.copy(
                            reviewedAt = Instant.ofEpochMilli(System.currentTimeMillis() - 60L * 3600_000L).toString()
                        )
                        try {
                            withContext(Dispatchers.IO) { NaminoriApi.postReview(t, clamped) }
                            Store.removePending(app, p)
                            pushed++
                        } catch (e2: ApiException) {
                            if (e2.isTemporary || e2.isAuth) {
                                if (e2.isAuth) {
                                    pendingTokenError = "Токен не подошёл"
                                    Store.clearToken(app)
                                }
                                return@withLock
                            }
                            Store.removePending(app, p)
                        } catch (e2: IOException) {
                            return@withLock
                        }
                    }
                    else -> {
                        // duplicate or another 4xx: the server will not accept it; drop it
                        Store.removePending(app, p)
                    }
                }
            } catch (e: IOException) {
                _state.update { it.copy(pending = Store.pendingCount(app)) }
                return@withLock
            }
        }
        _state.update { it.copy(pending = Store.pendingCount(app)) }
        // Reviews made offline have reached the server: refresh the saved deck in the background
        // (it also clears the offline marks; the media phase only fetches what is missing).
        if (pushed > 0 && t == token) {
            val key = offlineKey()
            val need = withContext(Dispatchers.IO) {
                OfflineStore.readMeta(app, key) != null && OfflineStore.hasOfflineMarks(app, key)
            }
            if (need && t == token) syncOffline(manual = false)
        }
    }

    companion object {
        private const val PREFETCH_TTL_MS = 90_000L
    }
}
