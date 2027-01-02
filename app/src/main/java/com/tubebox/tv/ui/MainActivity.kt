package com.tubebox.tv.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tubebox.tv.BuildConfig
import com.tubebox.tv.R
import com.tubebox.tv.data.KidsContentFilter
import com.tubebox.tv.data.UpdateChecker
import com.tubebox.tv.data.UserPreferencesStore
import com.tubebox.tv.data.VideoItem
import com.tubebox.tv.data.WatchHistoryStore
import com.tubebox.tv.data.YouTubeRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.Page

class MainActivity : AppCompatActivity() {

    private enum class Section { HOME, KIDS, MUSIC, GAMING, LIVE, PODCASTS, FAVORITES, HISTORY, SEARCH }

    private lateinit var etSearch: EditText
    private lateinit var btnSearch: TextView
    private lateinit var btnKidsMode: TextView
    private lateinit var btnAbout: TextView
    private lateinit var tabHome: TextView
    private lateinit var tabKids: TextView
    private lateinit var tabMusic: TextView
    private lateinit var tabGaming: TextView
    private lateinit var tabLive: TextView
    private lateinit var tabPodcasts: TextView
    private lateinit var tabFavorites: TextView
    private lateinit var tabHistory: TextView
    private lateinit var btnClearHistory: TextView
    private lateinit var tvSectionStatus: TextView
    private lateinit var svSearchHistory: View
    private lateinit var llSearchHistory: LinearLayout
    private lateinit var rvVideos: RecyclerView
    private lateinit var layoutLoading: View
    private lateinit var layoutMessage: View
    private lateinit var tvMessage: TextView
    private lateinit var btnRetry: TextView

    private lateinit var adapter: VideoGridAdapter
    private lateinit var historyStore: WatchHistoryStore
    private lateinit var prefsStore: UserPreferencesStore

    private var currentSection = Section.HOME
    private var currentSearchQuery = ""
    private var nextPage: Page? = null
    private var isLoadingMore = false
    private var loadJob: Job? = null
    private var lastBackPressedMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        historyStore = WatchHistoryStore(this)
        prefsStore = UserPreferencesStore(this)
        bindViews()
        setupGrid()
        setupSearch()
        setupTabs()
        applyKidsModeUi()

        selectSection(if (prefsStore.isKidsModeEnabled()) Section.KIDS else Section.HOME)
        checkAppUpdate()
    }

    private fun checkAppUpdate() {
        lifecycleScope.launch {
            val update = UpdateChecker.checkForUpdate() ?: return@launch
            if (isFinishing || isDestroyed) return@launch
            val notes = if (update.releaseNotes.isNotBlank()) "\n\n${update.releaseNotes}" else ""
            val sizeLabel = if (update.sizeBytes > 0L) {
                " (%.1f MB)".format(update.sizeBytes / 1_048_576.0)
            } else {
                ""
            }
            AlertDialog.Builder(this@MainActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Nova versão disponível (v${update.latestVersion})$sizeLabel")
                .setMessage("Uma atualização do TubeBox está disponível.$notes")
                .setPositiveButton("Atualizar agora") { _, _ ->
                    UpdateChecker.downloadAndInstall(this@MainActivity, update)
                }
                .setNegativeButton("Depois", null)
                .show()
                .getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus()
        }
    }

    override fun onResume() {
        super.onResume()
        if (currentSection == Section.HISTORY) {
            loadHistory()
        } else if (currentSection == Section.FAVORITES) {
            reloadCurrentSection()
        }
    }

    private fun bindViews() {
        etSearch = findViewById(R.id.etSearch)
        btnSearch = findViewById(R.id.btnSearch)
        btnKidsMode = findViewById(R.id.btnKidsMode)
        btnAbout = findViewById(R.id.btnAbout)
        tabHome = findViewById(R.id.tabHome)
        tabKids = findViewById(R.id.tabKids)
        tabMusic = findViewById(R.id.tabMusic)
        tabGaming = findViewById(R.id.tabGaming)
        tabLive = findViewById(R.id.tabLive)
        tabPodcasts = findViewById(R.id.tabPodcasts)
        tabFavorites = findViewById(R.id.tabFavorites)
        tabHistory = findViewById(R.id.tabHistory)
        btnClearHistory = findViewById(R.id.btnClearHistory)
        tvSectionStatus = findViewById(R.id.tvSectionStatus)
        svSearchHistory = findViewById(R.id.svSearchHistory)
        llSearchHistory = findViewById(R.id.llSearchHistory)
        rvVideos = findViewById(R.id.rvVideos)
        layoutLoading = findViewById(R.id.layoutLoading)
        layoutMessage = findViewById(R.id.layoutMessage)
        tvMessage = findViewById(R.id.tvMessage)
        btnRetry = findViewById(R.id.btnRetry)

        btnRetry.setOnClickListener { reloadCurrentSection() }
        btnClearHistory.setOnClickListener { confirmClearHistory() }
        btnKidsMode.setOnClickListener { handleKidsModeToggle() }
        btnAbout.setOnClickListener { showAboutDialog() }
    }

    private fun showAboutDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_about, null)
        view.findViewById<TextView>(R.id.tvAboutVersion).text =
            "Versão ${BuildConfig.VERSION_NAME}"
        view.findViewById<TextView>(R.id.btnAboutWebsite).setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.almtec.com.br")))
            }.onFailure {
                Toast.makeText(this, "Site: www.almtec.com.br", Toast.LENGTH_LONG).show()
            }
        }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.about_title)
            .setView(view)
            .setPositiveButton("Fechar", null)
            .show()
            .getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus()
    }

    private fun applyKidsModeUi() {
        val kids = prefsStore.isKidsModeEnabled()
        btnKidsMode.isSelected = kids
        btnKidsMode.text = if (kids) "🔒 Infantil: ON" else "👶 Infantil"

        val adultVisibility = if (kids) View.GONE else View.VISIBLE
        tabHome.visibility = adultVisibility
        tabMusic.visibility = adultVisibility
        tabGaming.visibility = adultVisibility
        tabLive.visibility = adultVisibility
        tabPodcasts.visibility = adultVisibility
        tabFavorites.visibility = adultVisibility

        val firstTabId = if (kids) R.id.tabKids else R.id.tabHome
        etSearch.nextFocusDownId = firstTabId
        btnSearch.nextFocusDownId = firstTabId
        btnKidsMode.nextFocusDownId = firstTabId
        btnAbout.nextFocusDownId = firstTabId
    }

    private fun handleKidsModeToggle() {
        if (!prefsStore.isKidsModeEnabled()) {
            showActivateKidsModeDialog()
        } else {
            showUnlockKidsModeDialog()
        }
    }

    private fun showActivateKidsModeDialog() {
        val pinInput = EditText(this).apply {
            hint = "PIN de 4 dígitos (padrão: 1234)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4))
            setText(prefsStore.getKidsPin())
            setSelection(text.length)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(pinInput)
        }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Ativar Modo Infantil")
            .setMessage(
                "Bloqueia vídeos impróprios, pesquisas sensíveis e oculta as abas adultas.\n\n" +
                    "Defina o PIN para sair depois (padrão: 1234):"
            )
            .setView(container)
            .setPositiveButton("Ativar") { _, _ ->
                val pin = pinInput.text?.toString()?.trim().orEmpty()
                if (pin.length == 4) {
                    prefsStore.setKidsPin(pin)
                }
                prefsStore.setKidsModeEnabled(true)
                applyKidsModeUi()
                selectSection(Section.KIDS)
                Toast.makeText(this, "Modo Infantil ativado", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showUnlockKidsModeDialog() {
        val pinInput = EditText(this).apply {
            hint = "Digite o PIN de 4 dígitos"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4))
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(pinInput)
        }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Sair do Modo Infantil")
            .setMessage("Digite o PIN para desbloquear o modo completo:")
            .setView(container)
            .setPositiveButton("Desbloquear") { _, _ ->
                val entered = pinInput.text?.toString()?.trim().orEmpty()
                if (entered == prefsStore.getKidsPin()) {
                    prefsStore.setKidsModeEnabled(false)
                    applyKidsModeUi()
                    selectSection(Section.HOME)
                    Toast.makeText(this, "Modo completo liberado", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "PIN incorreto", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun setupGrid() {
        adapter = VideoGridAdapter(
            onVideoClick = { item -> openPlayer(item) },
            onNearEnd = { loadMoreIfAvailable() },
            onVideoLongClick = { item ->
                if (currentSection == Section.HISTORY) {
                    historyStore.remove(item.url)
                    Toast.makeText(this, "Removido do histórico", Toast.LENGTH_SHORT).show()
                    loadHistory()
                }
            }
        )
        rvVideos.layoutManager = GridLayoutManager(this, 3)
        rvVideos.adapter = adapter
        rvVideos.setHasFixedSize(false)
        rvVideos.itemAnimator = null
    }

    private fun setupSearch() {
        etSearch.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                refreshSearchHistoryBar(showIfAvailable = true)
            }
        }

        etSearch.setOnEditorActionListener { _, actionId, event ->
            val isEnter = event != null &&
                event.action == KeyEvent.ACTION_DOWN &&
                (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER)
            if (actionId == EditorInfo.IME_ACTION_SEARCH || isEnter) {
                triggerSearch()
                true
            } else {
                false
            }
        }

        btnSearch.setOnClickListener { triggerSearch() }
    }

    private fun refreshSearchHistoryBar(showIfAvailable: Boolean) {
        val kids = prefsStore.isKidsModeEnabled()
        val queries = prefsStore.getSearchHistory()
            .filter { !kids || KidsContentFilter.isSafeSearchQuery(it) }
        if (!showIfAvailable || queries.isEmpty()) {
            svSearchHistory.visibility = View.GONE
            return
        }

        llSearchHistory.removeAllViews()
        val density = resources.displayMetrics.density
        val padH = (14 * density).toInt()
        val heightPx = (32 * density).toInt()
        val marginEnd = (8 * density).toInt()

        for (q in queries) {
            val chip = TextView(this).apply {
                text = "🕒 $q"
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 13f
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setBackgroundResource(R.drawable.bg_chip_selector)
                setPadding(padH, 0, padH, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    heightPx
                ).apply { setMargins(0, 0, marginEnd, 0) }
                setOnClickListener {
                    etSearch.setText(q)
                    triggerSearch()
                }
            }
            llSearchHistory.addView(chip)
        }

        val clearChip = TextView(this).apply {
            text = "✕ Limpar buscas"
            setTextColor(ContextCompat.getColor(context, R.color.text_hint))
            textSize = 12f
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setBackgroundResource(R.drawable.bg_button_selector)
            setPadding(padH, 0, padH, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                heightPx
            )
            setOnClickListener {
                prefsStore.clearSearchHistory()
                svSearchHistory.visibility = View.GONE
            }
        }
        llSearchHistory.addView(clearChip)
        svSearchHistory.visibility = View.VISIBLE
    }

    private fun setupTabs() {
        tabHome.setOnClickListener { selectSection(Section.HOME) }
        tabKids.setOnClickListener { selectSection(Section.KIDS) }
        tabMusic.setOnClickListener { selectSection(Section.MUSIC) }
        tabGaming.setOnClickListener { selectSection(Section.GAMING) }
        tabLive.setOnClickListener { selectSection(Section.LIVE) }
        tabPodcasts.setOnClickListener { selectSection(Section.PODCASTS) }
        tabFavorites.setOnClickListener { selectSection(Section.FAVORITES) }
        tabHistory.setOnClickListener { selectSection(Section.HISTORY) }
    }

    private fun triggerSearch() {
        val query = etSearch.text?.toString()?.trim().orEmpty()
        if (query.isEmpty()) {
            etSearch.requestFocus()
            return
        }
        hideKeyboard()
        svSearchHistory.visibility = View.GONE

        val kidsMode = prefsStore.isKidsModeEnabled()
        if (kidsMode && !KidsContentFilter.isSafeSearchQuery(query)) {
            Toast.makeText(this, "Busca bloqueada pelo Modo Infantil", Toast.LENGTH_SHORT).show()
            return
        }

        // Allow pasting direct YouTube links straight into the search box
        if (query.startsWith("http://") || query.startsWith("https://") ||
            query.contains("youtube.com/watch") || query.contains("youtu.be/")
        ) {
            if (kidsMode) {
                Toast.makeText(this, "Links diretos bloqueados no Modo Infantil", Toast.LENGTH_SHORT).show()
                return
            }
            val normalizedUrl = if (query.startsWith("http")) query else "https://$query"
            openPlayer(
                VideoItem(
                    url = normalizedUrl,
                    title = "Vídeo do YouTube",
                    uploader = "",
                    thumbnailUrl = "",
                    durationSeconds = 0L,
                    viewCount = -1L,
                    isLive = false
                )
            )
            return
        }

        prefsStore.addSearchQuery(query)
        currentSearchQuery = query
        selectSection(Section.SEARCH)
    }

    private fun selectSection(section: Section) {
        val kids = prefsStore.isKidsModeEnabled()
        val safeSection = if (kids && section != Section.KIDS && section != Section.HISTORY && section != Section.SEARCH) {
            Section.KIDS
        } else {
            section
        }
        currentSection = safeSection
        nextPage = null
        isLoadingMore = false
        if (safeSection != Section.SEARCH) {
            svSearchHistory.visibility = View.GONE
        }
        updateTabSelection(safeSection)
        reloadCurrentSection()
    }

    private fun updateTabSelection(section: Section) {
        tabHome.isSelected = section == Section.HOME
        tabKids.isSelected = section == Section.KIDS
        tabMusic.isSelected = section == Section.MUSIC
        tabGaming.isSelected = section == Section.GAMING
        tabLive.isSelected = section == Section.LIVE
        tabPodcasts.isSelected = section == Section.PODCASTS
        tabFavorites.isSelected = section == Section.FAVORITES
        tabHistory.isSelected = section == Section.HISTORY
        btnClearHistory.visibility = View.GONE
    }

    private fun reloadCurrentSection() {
        loadJob?.cancel()

        if (currentSection == Section.HISTORY) {
            loadHistory()
            return
        }

        if (currentSection == Section.FAVORITES) {
            loadFavorites()
            return
        }

        val kidsMode = prefsStore.isKidsModeEnabled()
        tvSectionStatus.text = when (currentSection) {
            Section.HOME -> "Destaques no Brasil"
            Section.KIDS -> "Tendências Infantis"
            Section.MUSIC -> "Música em alta"
            Section.GAMING -> "Jogos em alta"
            Section.LIVE -> "Transmissões ao vivo"
            Section.PODCASTS -> "Podcasts"
            Section.SEARCH -> if (kidsMode) "Busca infantil: \"$currentSearchQuery\"" else "Busca: \"$currentSearchQuery\""
            Section.FAVORITES -> "Canais favoritos"
            Section.HISTORY -> "Assistidos recentemente"
        }

        showLoading()
        loadJob = lifecycleScope.launch {
            runCatching {
                when (currentSection) {
                    Section.HOME -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_HOME, kidsMode = kidsMode)
                    Section.KIDS -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_KIDS, kidsMode = true)
                    Section.MUSIC -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_MUSIC, kidsMode = kidsMode)
                    Section.GAMING -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_GAMING, kidsMode = kidsMode)
                    Section.LIVE -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_LIVE, kidsMode = kidsMode)
                    Section.PODCASTS -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_PODCASTS, kidsMode = kidsMode)
                    Section.SEARCH -> {
                        val effectiveQuery = if (kidsMode && !currentSearchQuery.lowercase().contains("infantil")) {
                            "$currentSearchQuery infantil"
                        } else {
                            currentSearchQuery
                        }
                        val page = YouTubeRepository.search(effectiveQuery)
                        if (kidsMode) {
                            page.copy(items = KidsContentFilter.filterItems(page.items))
                        } else {
                            page
                        }
                    }
                    Section.FAVORITES, Section.HISTORY -> error("Handled above")
                }
            }.onSuccess { page ->
                nextPage = page.nextPage
                if (page.items.isEmpty()) {
                    val emptyMsg = if (currentSection == Section.SEARCH) {
                        getString(R.string.empty_results)
                    } else {
                        getString(R.string.error_generic)
                    }
                    showMessage(emptyMsg, showRetry = currentSection != Section.SEARCH)
                } else {
                    adapter.submitList(page.items)
                    showGrid()
                    rvVideos.scrollToPosition(0)
                    if (currentSection == Section.SEARCH || currentFocus == null) {
                        rvVideos.post { rvVideos.getChildAt(0)?.requestFocus() }
                    }
                }
            }.onFailure { err ->
                val detail = err.localizedMessage?.take(120).orEmpty()
                val msg = if (detail.isNotBlank()) {
                    "${getString(R.string.error_generic)}\n($detail)"
                } else {
                    getString(R.string.error_generic)
                }
                showMessage(msg, showRetry = true)
            }
        }
    }

    private fun loadFavorites() {
        val channels = prefsStore.getFavoriteChannels()
        tvSectionStatus.text = if (channels.isEmpty()) {
            "Canais favoritos"
        } else {
            "${channels.size} canal(is) seguido(s)"
        }

        if (channels.isEmpty()) {
            adapter.submitList(emptyList())
            showMessage(getString(R.string.empty_favorites), showRetry = false)
            return
        }

        showLoading()
        loadJob = lifecycleScope.launch {
            runCatching {
                YouTubeRepository.loadFavoritesFeed(channels)
            }.onSuccess { page ->
                if (page.items.isEmpty()) {
                    showMessage(getString(R.string.error_generic), showRetry = true)
                } else {
                    adapter.submitList(page.items)
                    showGrid()
                    rvVideos.scrollToPosition(0)
                }
            }.onFailure {
                showMessage(getString(R.string.error_generic), showRetry = true)
            }
        }
    }

    private fun loadHistory() {
        val kids = prefsStore.isKidsModeEnabled()
        tvSectionStatus.text = "Assistidos recentemente (segure OK para remover)"
        val raw = historyStore.getAll()
        val items = if (kids) KidsContentFilter.filterItems(raw) else raw
        if (items.isEmpty()) {
            btnClearHistory.visibility = View.GONE
            adapter.submitList(emptyList())
            showMessage(getString(R.string.empty_history), showRetry = false)
        } else {
            btnClearHistory.visibility = if (kids) View.GONE else View.VISIBLE
            adapter.submitList(items)
            showGrid()
            rvVideos.scrollToPosition(0)
        }
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Limpar histórico")
            .setMessage("Deseja apagar todos os vídeos do seu histórico e progresso salvo?")
            .setPositiveButton("Limpar tudo") { _, _ ->
                historyStore.clear()
                loadHistory()
                Toast.makeText(this, "Histórico limpo", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
            .getButton(AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
    }

    private fun loadMoreIfAvailable() {
        val pageToken = nextPage ?: return
        if (isLoadingMore) return
        if (currentSection == Section.HISTORY || currentSection == Section.FAVORITES) return

        val kidsMode = prefsStore.isKidsModeEnabled()
        isLoadingMore = true
        lifecycleScope.launch {
            runCatching {
                when (currentSection) {
                    Section.HOME -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_HOME, pageToken, kidsMode)
                    Section.KIDS -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_KIDS, pageToken, true)
                    Section.SEARCH -> {
                        val effectiveQuery = if (kidsMode && !currentSearchQuery.lowercase().contains("infantil")) {
                            "$currentSearchQuery infantil"
                        } else {
                            currentSearchQuery
                        }
                        val more = YouTubeRepository.search(effectiveQuery, pageToken)
                        if (kidsMode) more.copy(items = KidsContentFilter.filterItems(more.items)) else more
                    }
                    Section.MUSIC -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_MUSIC, pageToken, kidsMode)
                    Section.GAMING -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_GAMING, pageToken, kidsMode)
                    Section.LIVE -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_LIVE, pageToken, kidsMode)
                    Section.PODCASTS -> YouTubeRepository.loadCategory(YouTubeRepository.CATEGORY_PODCASTS, pageToken, kidsMode)
                    Section.FAVORITES, Section.HISTORY -> null
                }
            }.onSuccess { more ->
                if (more != null) {
                    nextPage = more.nextPage
                    adapter.appendItems(more.items)
                }
            }
            isLoadingMore = false
        }
    }

    private fun openPlayer(item: VideoItem) {
        historyStore.record(item)
        val queueJson = JSONArray().apply {
            for (q in adapter.getQueueAfter(item)) {
                put(
                    JSONObject().apply {
                        put("url", q.url)
                        put("title", q.title)
                        put("uploader", q.uploader)
                        put("thumbnailUrl", q.thumbnailUrl)
                        put("durationSeconds", q.durationSeconds)
                        put("isLive", q.isLive)
                    }
                )
            }
        }.toString()

        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_VIDEO_URL, item.url)
            putExtra(PlayerActivity.EXTRA_VIDEO_TITLE, item.title)
            putExtra(PlayerActivity.EXTRA_VIDEO_UPLOADER, item.uploader)
            putExtra(PlayerActivity.EXTRA_VIDEO_THUMB, item.thumbnailUrl)
            putExtra(PlayerActivity.EXTRA_FALLBACK_QUEUE, queueJson)
        }
        startActivity(intent)
    }

    private fun showLoading() {
        layoutLoading.visibility = View.VISIBLE
        layoutMessage.visibility = View.GONE
        rvVideos.visibility = View.INVISIBLE
    }

    private fun showGrid() {
        layoutLoading.visibility = View.GONE
        layoutMessage.visibility = View.GONE
        rvVideos.visibility = View.VISIBLE
    }

    private fun showMessage(text: String, showRetry: Boolean) {
        layoutLoading.visibility = View.GONE
        rvVideos.visibility = View.GONE
        layoutMessage.visibility = View.VISIBLE
        tvMessage.text = text
        btnRetry.visibility = if (showRetry) View.VISIBLE else View.GONE
        if (showRetry) {
            btnRetry.post { btnRetry.requestFocus() }
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(etSearch.windowToken, 0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (svSearchHistory.visibility == View.VISIBLE) {
            svSearchHistory.visibility = View.GONE
            return
        }
        val homeSection = if (prefsStore.isKidsModeEnabled()) Section.KIDS else Section.HOME
        if (currentSection != homeSection) {
            selectSection(homeSection)
            (if (prefsStore.isKidsModeEnabled()) tabKids else tabHome).requestFocus()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastBackPressedMs < 2000L) {
            super.onBackPressed()
        } else {
            lastBackPressedMs = now
            Toast.makeText(this, R.string.back_to_exit, Toast.LENGTH_SHORT).show()
        }
    }
}
