package com.lagradost.cloudstream3.ui.home

import android.os.Build
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.APIHolder.getApiFromNameNull
import com.lagradost.cloudstream3.CloudStreamApp.Companion.context
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getKey
import com.lagradost.cloudstream3.CloudStreamApp.Companion.setKey
import com.lagradost.cloudstream3.CommonActivity.activity
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.amap
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.mvvm.debugAssert
import com.lagradost.cloudstream3.mvvm.debugWarning
import com.lagradost.cloudstream3.mvvm.launchSafe
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.ui.APIRepository
import com.lagradost.cloudstream3.ui.APIRepository.Companion.noneApi
import com.lagradost.cloudstream3.ui.APIRepository.Companion.randomApi
import com.lagradost.cloudstream3.ui.WatchType
import com.lagradost.cloudstream3.ui.quicksearch.QuickSearchFragment
import com.lagradost.cloudstream3.ui.search.SEARCH_ACTION_FOCUSED
import com.lagradost.cloudstream3.ui.search.SearchClickCallback
import com.lagradost.cloudstream3.ui.search.SearchHelper
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import com.lagradost.cloudstream3.utils.AppContextUtils.addProgramsToContinueWatching
import com.lagradost.cloudstream3.utils.AppContextUtils.filterHomePageListByFilmQuality
import com.lagradost.cloudstream3.utils.AppContextUtils.filterProviderByPreferredMedia
import com.lagradost.cloudstream3.utils.AppContextUtils.filterSearchResultByFilmQuality
import com.lagradost.cloudstream3.utils.AppContextUtils.loadResult
import com.lagradost.cloudstream3.utils.Coroutines.ioSafe
import com.lagradost.cloudstream3.utils.DOWNLOAD_HEADER_CACHE
import com.lagradost.cloudstream3.utils.DOWNLOAD_HEADER_CACHE_BACKUP
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.DataStoreHelper.deleteAllResumeStateIds
import com.lagradost.cloudstream3.utils.DataStoreHelper.getAllResumeStateIds
import com.lagradost.cloudstream3.utils.DataStoreHelper.getAllWatchStateIds
import com.lagradost.cloudstream3.utils.DataStoreHelper.getBookmarkedData
import com.lagradost.cloudstream3.utils.DataStoreHelper.getCurrentAccount
import com.lagradost.cloudstream3.utils.DataStoreHelper.getLastWatched
import com.lagradost.cloudstream3.utils.DataStoreHelper.getResultWatchState
import com.lagradost.cloudstream3.utils.DataStoreHelper.getViewPos
import com.lagradost.cloudstream3.utils.downloader.DownloadObjects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.util.EnumSet
import java.util.concurrent.CopyOnWriteArrayList

private var lastStreamXLoadedMode: String = ""
private val streamXMemoryCache = java.util.concurrent.ConcurrentHashMap<String, Map<String, HomeViewModel.ExpandableHomepageList>>()

private fun saveStreamXDiskCache(ctx: android.content.Context?, mode: String, map: Map<String, HomeViewModel.ExpandableHomepageList>) {
    if (ctx == null || map.isEmpty()) return
    try {
        val root = org.json.JSONArray()
        for ((_, sec) in map.entries.take(60)) {
            val itemsArr = org.json.JSONArray()
            for (item in sec.list.list.take(60)) {
                itemsArr.put(org.json.JSONObject().apply {
                    put("name", item.name)
                    put("url", item.url)
                    put("apiName", item.apiName)
                    put("posterUrl", item.posterUrl ?: "")
                    put("type", item.type?.name ?: "Movie")
                })
            }
            if (itemsArr.length() > 0) {
                root.put(org.json.JSONObject().apply {
                    put("title", sec.list.name)
                    put("items", itemsArr)
                })
            }
        }
        if (root.length() > 0) {
            ctx.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                .edit().putString("disk_home_cache_$mode", root.toString()).apply()
        }
    } catch (_: Throwable) {}
}

private fun loadStreamXDiskCache(ctx: android.content.Context?, mode: String): Map<String, HomeViewModel.ExpandableHomepageList> {
    if (ctx == null) return emptyMap()
    val out = linkedMapOf<String, HomeViewModel.ExpandableHomepageList>()
    try {
        val raw = ctx.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
            .getString("disk_home_cache_$mode", null) ?: return emptyMap()
        val root = org.json.JSONArray(raw)
        for (i in 0 until root.length()) {
            val secObj = root.getJSONObject(i)
            val title = secObj.optString("title")
            val itemsArr = secObj.optJSONArray("items") ?: continue
            val list = ArrayList<com.lagradost.cloudstream3.SearchResponse>(itemsArr.length())
            for (j in 0 until itemsArr.length()) {
                val it = itemsArr.getJSONObject(j)
                val tvType = try {
                    com.lagradost.cloudstream3.TvType.valueOf(it.optString("type", "Movie"))
                } catch (_: Throwable) { com.lagradost.cloudstream3.TvType.Movie }
                val poster = it.optString("posterUrl").ifBlank { null }
                val itemName = it.optString("name")
                val itemUrl = it.optString("url")
                val itemApi = it.optString("apiName")
                list.add(
                    object : com.lagradost.cloudstream3.SearchResponse {
                        override var name: String = itemName
                        override var url: String = itemUrl
                        override var apiName: String = itemApi
                        override var type: com.lagradost.cloudstream3.TvType? = tvType
                        override var posterUrl: String? = poster
                        override var posterHeaders: Map<String, String>? = null
                        override var quality: com.lagradost.cloudstream3.SearchQuality? = null
                        override var id: Int? = null
                        override var score: com.lagradost.cloudstream3.Score? = null
                    }
                )
            }
            if (list.isNotEmpty()) {
                out[title] = HomeViewModel.ExpandableHomepageList(
                    com.lagradost.cloudstream3.HomePageList(title, list),
                    1,
                    true
                )
            }
        }
    } catch (_: Throwable) {}
    return out
}

class HomeViewModel : ViewModel() {
    companion object {
        suspend fun getResumeWatching(): List<DataStoreHelper.ResumeWatchingResult>? {
            val resumeWatching = withContext(Dispatchers.IO) {
                getAllResumeStateIds()?.mapNotNull { id ->
                    getLastWatched(id)
                }?.sortedBy { -it.updateTime }
            }
            val resumeWatchingResult = withContext(Dispatchers.IO) {
                resumeWatching?.mapNotNull { resume ->
                    val headerCache = getKey<DownloadObjects.DownloadHeaderCached>(
                        DOWNLOAD_HEADER_CACHE,
                        resume.parentId.toString()
                    )

                    val data = if (headerCache == null) {
                        // We store resume watching data in download header cache
                        // Because downloads automatically pruned outdated download headers we
                        // removed resume watching data. We should restore the data for affected users.
                        val oldData = getKey<DownloadObjects.DownloadHeaderCached>(
                            DOWNLOAD_HEADER_CACHE_BACKUP,
                            resume.parentId.toString()
                        ) ?: return@mapNotNull null

                        // Restore data
                        setKey(DOWNLOAD_HEADER_CACHE, resume.parentId.toString(), oldData)
                        oldData
                    } else {
                        headerCache
                    }

                    val watchPos = getViewPos(resume.episodeId)

                    DataStoreHelper.ResumeWatchingResult(
                        data.name,
                        data.url,
                        data.apiName,
                        data.type,
                        data.poster,
                        watchPos,
                        resume.episodeId,
                        resume.parentId,
                        resume.episode,
                        resume.season,
                        resume.isFromDownload
                    )
                }
            }
            return resumeWatchingResult
        }
    }

    fun deleteResumeWatching() {
        deleteAllResumeStateIds()
        loadResumeWatching()
    }

    fun deleteBookmarks(list: List<SearchResponse>) {
        list.forEach { DataStoreHelper.deleteBookmarkedData(it.id) }
        loadStoredData()
    }

    var repo: APIRepository? = null

    private val _apiName = MutableLiveData<String>()
    val apiName: LiveData<String> = _apiName

    private val _currentAccount = MutableLiveData<DataStoreHelper.Account?>()
    val currentAccount: MutableLiveData<DataStoreHelper.Account?> = _currentAccount

    private val _randomItems = MutableLiveData<List<SearchResponse>?>(null)
    val randomItems: LiveData<List<SearchResponse>?> = _randomItems

    private var currentShuffledList: List<SearchResponse> = listOf()

    private fun autoloadRepo(): APIRepository {
        return APIRepository(apis.withLock { apis.first { it.hasMainPage } })
    }

    private val _availableWatchStatusTypes =
        MutableLiveData<Pair<Set<WatchType>, Set<WatchType>>>()
    val availableWatchStatusTypes: LiveData<Pair<Set<WatchType>, Set<WatchType>>> =
        _availableWatchStatusTypes
    private val _bookmarks = MutableLiveData<Pair<Boolean, List<SearchResponse>>>()
    val bookmarks: LiveData<Pair<Boolean, List<SearchResponse>>> = _bookmarks

    private val _resumeWatching = MutableLiveData<List<SearchResponse>>()
    private val _preview = MutableLiveData<Resource<Pair<Boolean, List<LoadResponse>>>>()
    private val previewResponses = CopyOnWriteArrayList<LoadResponse>()
    private val previewResponsesAdded = mutableSetOf<String>()

    val resumeWatching: LiveData<List<SearchResponse>> = _resumeWatching
    val preview: LiveData<Resource<Pair<Boolean, List<LoadResponse>>>> = _preview

    private fun loadResumeWatching() = viewModelScope.launchSafe {
        val resumeWatchingResult = getResumeWatching()
        if (isLayout(TV) && resumeWatchingResult != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ioSafe {
                // this WILL crash on non tvs, so keep this inside a try catch
                activity?.addProgramsToContinueWatching(resumeWatchingResult)
            }
        }
        resumeWatchingResult?.let {
            _resumeWatching.postValue(it)
        }
    }

    fun loadStoredData(preferredWatchStatus: Set<WatchType>?) = viewModelScope.launchSafe {
        val watchStatusIds = withContext(Dispatchers.IO) {
            getAllWatchStateIds()?.map { id ->
                Pair(id, getResultWatchState(id))
            }
        }?.distinctBy { it.first } ?: return@launchSafe

        val length = WatchType.entries.size
        val currentWatchTypes = mutableSetOf<WatchType>()

        for (watch in watchStatusIds) {
            currentWatchTypes.add(watch.second)
            if (currentWatchTypes.size >= length) {
                break
            }
        }

        currentWatchTypes.remove(WatchType.NONE)

        if (currentWatchTypes.size <= 0) {
            DataStoreHelper.homeBookmarkedList = intArrayOf()
            _availableWatchStatusTypes.postValue(setOf<WatchType>() to setOf())
            _bookmarks.postValue(Pair(false, ArrayList()))
            return@launchSafe
        }

        val watchPrefNotNull = preferredWatchStatus ?: EnumSet.of(currentWatchTypes.first())
        //if (currentWatchTypes.any { watchPrefNotNull.contains(it) }) watchPrefNotNull else listOf(currentWatchTypes.first())

        DataStoreHelper.homeBookmarkedList = watchPrefNotNull.map { it.internalId }.toIntArray()
        _availableWatchStatusTypes.postValue(

            watchPrefNotNull to
                    currentWatchTypes,

            )

        val list = withContext(Dispatchers.IO) {
            watchStatusIds.filter { watchPrefNotNull.contains(it.second) }
                .mapNotNull { getBookmarkedData(it.first) }
                .sortedBy { -it.latestUpdatedTime }
        }
        _bookmarks.postValue(Pair(true, list))
    }

    private var onGoingLoad: Job? = null
    private var isCurrentlyLoadingName: String? = null
    private fun loadAndCancel(api: MainAPI) {
        //println("loaded ${api.name}")
        onGoingLoad?.cancel()
        isCurrentlyLoadingName = api.name
        onGoingLoad = load(api)
    }

    data class ExpandableHomepageList(
        var list: HomePageList,
        var currentPage: Int,
        var hasNext: Boolean,
    )

    private val expandable: MutableMap<String, ExpandableHomepageList> = mutableMapOf()
    private val _page =
        MutableLiveData<Resource<Map<String, ExpandableHomepageList>>>(Resource.Loading())
    val page: LiveData<Resource<Map<String, ExpandableHomepageList>>> = _page

    val lock: MutableSet<String> = mutableSetOf()

    suspend fun expandAndReturn(name: String): ExpandableHomepageList? {
        if (lock.contains(name)) return null
        lock += name

        repo?.apply {
            waitForHomeDelay()

            expandable[name]?.let { current ->
                debugAssert({ !current.hasNext }) {
                    "Expand called when not needed"
                }

                val nextPage = current.currentPage + 1
                val next = getMainPage(nextPage, mainPage.indexOfFirst { it.name == name })
                if (next is Resource.Success) {
                    next.value.filterNotNull().forEach { main ->
                        main.items.forEach { newList ->
                            val key = newList.name
                            expandable[key]?.apply {
                                hasNext = main.hasNext
                                currentPage = nextPage

                                debugWarning({ newList.list.any { outer -> this.list.list.any { it.url == outer.url } } }) {
                                    "Expanded contained an item that was previously already in the list\n${list.name} = ${this.list.list}\n${newList.name} = ${newList.list}"
                                }

                                this.list.list += newList.list
                                this.list.list.distinctBy { it.url } // just to be sure we are not adding the same shit for some reason
                            } ?: debugWarning {
                                "Expanded an item not in main load named $key, current list is ${expandable.keys}"
                            }
                        }
                    }
                } else {
                    current.hasNext = false
                }
            }
            
                        _page.postValue(Resource.Success(expandable))
        }

        lock -= name

        return expandable[name]
    }

    // this is soo over engineered, but idk how I can make it clean without making the main api harder to use :pensive:
    fun expand(name: String) = viewModelScope.launchSafe {
        expandAndReturn(name)
    }

    // returns the amount of items added and modifies current
    private suspend fun updatePreviewResponses(
        current: MutableList<LoadResponse>,
        alreadyAdded: MutableSet<String>,
        shuffledList: List<SearchResponse>,
        size: Int
    ): Int {
        var count = 0

        val addItems = arrayListOf<SearchResponse>()
        for (searchResponse in shuffledList) {
            if (!alreadyAdded.contains(searchResponse.url)) {
                addItems.add(searchResponse)
                previewResponsesAdded.add(searchResponse.url)
                if (++count >= size) {
                    break
                }
            }
        }

        val add = addItems.amap { searchResponse ->
            repo?.load(searchResponse.url)
        }.mapNotNull { if (it != null && it is Resource.Success) it.value else null }
        current.addAll(add)
        return add.size
    }

    private var addJob: Job? = null
    fun loadMoreHomeScrollResponses() {
        addJob = ioSafe {
            updatePreviewResponses(previewResponses, previewResponsesAdded, currentShuffledList, 1)
            _preview.postValue(Resource.Success((previewResponsesAdded.size < currentShuffledList.size) to previewResponses))

        }
    }

    private fun load(api: MainAPI): Job = ioSafe {
        repo = //if (api != null) {
            APIRepository(api)
        //} else {
        //    autoloadRepo()
        //}

        _apiName.postValue(repo?.name)
        _randomItems.postValue(listOf())

        val sp = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
        val streamxMode = sp?.getString("home_mode", "AUTO") ?: "AUTO"
        val familyMode = sp?.getBoolean("family_mode", true) ?: true
        val isExplicitProvider = (streamxMode == "LIVE_PLUGIN") || (api.name != noneApi.name && api.name != randomApi.name)
        val allApis = synchronized(com.lagradost.cloudstream3.APIHolder.apis) {
            com.lagradost.cloudstream3.APIHolder.apis.toList()
        }
        val filteredByMode = allApis.filter { candidate ->
            val strictAdultRegex = Regex("(?i)(nsfw|18\\+|adult|xxx|porn|jav|hentai|erotic|gizli|kraptor|jasmin|passie|xyls|mix|cam|sexy|uncensored|brazzers|playboy|xvideos|xnxx|pornhub|spankbang|redtube|youporn|strip|naughty|mms|viral)")
            val strictLiveRegex = Regex("(?i)(iptv|live|tv|channel|livestream|news|sports|radio|jio|cric|daddy|castle|clown|ntv|cinetv|livxow|playztv|easyplay|stream4liv|nepu|quickiptv|sony iptv)")
            val hasAdult = candidate.supportedTypes.contains(com.lagradost.cloudstream3.TvType.NSFW) ||
                strictAdultRegex.containsMatchIn(candidate.name) ||
                strictAdultRegex.containsMatchIn(candidate.mainUrl)
            val isLive = (candidate.supportedTypes.contains(com.lagradost.cloudstream3.TvType.Live) ||
                strictLiveRegex.containsMatchIn(candidate.name)) && !hasAdult
            val isKids = candidate.supportedTypes.contains(com.lagradost.cloudstream3.TvType.Cartoon) ||
                candidate.supportedTypes.contains(com.lagradost.cloudstream3.TvType.Anime) ||
                candidate.name.contains("kid", true) || candidate.name.contains("cartoon", true)
            when (streamxMode) {
                "ADULT" -> !familyMode && hasAdult
                "LIVE_PLUGIN" -> !hasAdult && isLive
                "KIDS" -> !hasAdult && !isLive && isKids
                else -> !hasAdult && !isLive // Auto: ONLY Movies, Series, Dramas, Anime, Cartoons (Zero Live TV channels)
            }
        }

        val eligibleModeMainPageApis = filteredByMode.filter { it.hasMainPage }
        val canRunStreamxAggregation = streamxMode in setOf("AUTO", "KIDS", "ADULT") &&
            !isExplicitProvider &&
            eligibleModeMainPageApis.isNotEmpty()
        android.util.Log.d(
            "StreamXHome",
            "load(api=${api.name}) mode=$streamxMode explicit=$isExplicitProvider allApis=${allApis.size} modeApis=${filteredByMode.size} mainPageApis=${eligibleModeMainPageApis.size} runAgg=$canRunStreamxAggregation"
        )

        if (!canRunStreamxAggregation && repo?.hasMainPage != true) {
            _page.postValue(Resource.Success(emptyMap()))
            _preview.postValue(Resource.Success(Pair(false, emptyList())))
            return@ioSafe
        }


        val peekPrefs = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
        val peekNext = peekPrefs?.getBoolean("load_next_batch_flag", false) ?: false
        if (!peekNext && expandable.isEmpty()) {
            val cachedMap = streamXMemoryCache[streamxMode] ?: loadStreamXDiskCache(context, streamxMode)
            if (!cachedMap.isNullOrEmpty() && streamxMode != "LIVE_PLUGIN") {
            streamXMemoryCache[streamxMode] = cachedMap
            expandable.putAll(cachedMap)
            _page.postValue(Resource.Success(expandable.toMap()))
        } else if (expandable.isEmpty() || streamxMode != lastStreamXLoadedMode) {
            _page.postValue(Resource.Loading())
            _preview.postValue(Resource.Loading())
        }
        }
        // cancel the current preview expand as that is no longer relevant
        addJob?.cancel()

        val prefs = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
        val isNextBatch = prefs?.getBoolean("load_next_batch_flag", false) == true
        if (isNextBatch) prefs?.edit()?.putBoolean("load_next_batch_flag", false)?.apply()

        val deadDomains = Regex("(cumlouder|videocelebs|doflix|quickiptv|publicsports|sony iptv|nepu|test|dummy|example)", RegexOption.IGNORE_CASE)
            val activeCleanApis = allApis.filter { it.hasMainPage && !deadDomains.containsMatchIn(it.name) && !deadDomains.containsMatchIn(it.mainUrl) }
            val sortedModeApis = eligibleModeMainPageApis.sortedByDescending { candidate ->
            val n = candidate.name.lowercase()
            when {
                listOf("multi", "dual", "hindi", "urdu", "dubbed", "bollywood", "desi", "pak").any { n.contains(it) } -> 100
                listOf("hdhub", "vega", "moviesmod", "filmy", "katmovie", "uhd", "4k").any { n.contains(it) } -> 80
                else -> 10
            }
        }
        val batchSize = 24
        val prevLoaded = if (canRunStreamxAggregation && isNextBatch) {
            (prefs?.getInt("loaded_provider_count", batchSize) ?: batchSize).coerceAtMost(sortedModeApis.size)
        } else 0
        val targetCount = if (canRunStreamxAggregation) {
            (prevLoaded + batchSize).coerceAtMost(sortedModeApis.size)
        } else 0
        val batchApis = if (canRunStreamxAggregation) {
            sortedModeApis.subList(prevLoaded, targetCount)
        } else emptyList()

        if (canRunStreamxAggregation) {
            prefs?.edit()
                ?.putInt("loaded_provider_count", targetCount)
                ?.putInt("total_eligible_providers", sortedModeApis.size)
                ?.putBoolean("has_more_providers", targetCount < sortedModeApis.size)
                ?.apply()
        }

        val reposToLoad = if (streamxMode == "LIVE_PLUGIN") {
            val badLive = Regex("(quickiptv|publicsports|sony iptv|nepu)", RegexOption.IGNORE_CASE)
            val liveApis = allApis.filter { !badLive.containsMatchIn(it.name) && Regex("(iptv|live|tv|jio|cric|stream4liv|playztv|easyplay|cinetv)", RegexOption.IGNORE_CASE).containsMatchIn(it.name) }
            (if (liveApis.isNotEmpty()) liveApis.take(16) else listOfNotNull(repo?.api)).map { APIRepository(it) }
        } else if (canRunStreamxAggregation) {
            batchApis.sortedByDescending { api ->
                val n = api.name.lowercase()
                when {
                    listOf("moviebox", "vegamovies", "hdhub", "moviesmod", "filmy", "desi", "multi", "bolly", "hindi", "4k", "cine").any { n.contains(it) } -> 100
                    listOf("anime", "toon", "cartoon", "drama", "kdrama").any { n.contains(it) } -> 20
                    else -> 50
                }
            }.map { APIRepository(it) }
        } else if (isExplicitProvider) {
            listOfNotNull(repo)
        } else if (filteredByMode.isNotEmpty()) {
            filteredByMode.take(batchSize).map { APIRepository(it) }
        } else {
            val fallback = context?.filterProviderByPreferredMedia().orEmpty()
            if (fallback.isNotEmpty()) fallback.take(batchSize).map { APIRepository(it) } else listOfNotNull(repo)
        }
        if (canRunStreamxAggregation) {
            val batchNum = (prevLoaded / batchSize) + 1
            android.util.Log.d(
                "StreamXHome",
                "Batch #$batchNum mode=$streamxMode loading=${reposToLoad.size} ($prevLoaded..$targetCount of ${sortedModeApis.size})"
            )
        }

        val aggregatedHomePages = java.util.Collections.synchronizedList(mutableListOf<com.lagradost.cloudstream3.HomePageResponse>())
        var lastFailure: Resource.Failure? = null

        val pool = java.util.concurrent.Executors.newFixedThreadPool(16)
        try {
            val futures = reposToLoad.map { providerRepo ->
                pool.submit {
                    val res = try {
                        kotlinx.coroutines.runBlocking {
                            kotlinx.coroutines.withTimeoutOrNull(1800L) {
                                when (streamxMode) {
                                        "ACTION" -> providerRepo.search("Action", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("🔥 Action & Thriller (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "HORROR" -> providerRepo.search("Horror", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("👻 Horror & Mystery (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "COMEDY" -> providerRepo.search("Comedy", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("😂 Comedy & Punjabi (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "PAKISTANI" -> providerRepo.search("Pakistani", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("🇵🇰 Pakistani Dramas (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "KIDS" -> providerRepo.search("Cartoon", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("🧸 Cartoons & Anime (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "MUSIC" -> providerRepo.search("Song", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("🎵 Music & Songs (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "SPORTS" -> providerRepo.search("Cricket", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("🏏 Sports & Highlights (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "ROMANCE" -> if (familyMode) Resource.Success(emptyList()) else providerRepo.search("Romance", 1).let { r -> if (r is Resource.Success && r.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("❤️ Romance & Drama (${providerRepo.name})", r.value.items))))) else Resource.Success(emptyList()) }
                                        "LIVE_PLUGIN" -> {
                                            val cCode = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)?.getString("live_plugin_country", "PK") ?: "PK"
                                            val q = when (cCode) { "PK" -> "Pakistan"; "IN" -> "India"; "SPORTS" -> "Sports"; "NEWS" -> "News"; else -> "TV" }
                                            val sr = providerRepo.search(q, 1)
                                            if (sr is Resource.Success && sr.value.items.isNotEmpty()) Resource.Success(listOf(com.lagradost.cloudstream3.newHomePageResponse(listOf(com.lagradost.cloudstream3.HomePageList("📡 $q Live (${providerRepo.name})", sr.value.items)))))
                                            else providerRepo.getMainPage(1, null)
                                        }
                                        else -> providerRepo.getMainPage(1, null)
                                    }
                            }
                        }
                    } catch (_: Throwable) {
                        null
                    }
                    when (res) {
                        is Resource.Success -> {
                            res.value.filterNotNull().forEach { aggregatedHomePages.add(it) }
                        }
                        is Resource.Failure -> {
                            lastFailure = res
                        }
                        else -> Unit
                    }
                }
            }
            futures.forEach { try { it.get(3, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Throwable) {} }
        } finally {
            pool.shutdownNow()
        }

        val data: Resource<List<com.lagradost.cloudstream3.HomePageResponse?>>? = when {
            aggregatedHomePages.isNotEmpty() -> Resource.Success(
                aggregatedHomePages.sortedByDescending { row ->
                    val t = row.items.joinToString(" ") { it.name + " " + it.list.joinToString(" ") { m -> m.name } }.lowercase()
                    if (streamxMode == "LIVE_PLUGIN") {
                        when {
                            listOf("pakistan", "pk", "urdu", "geo", "ary", "ptv", "hum", "samaa", "dunya", "express").any { t.contains(it) } -> 100
                            listOf("india", "hindi", "star", "sony", "zee", "colors").any { t.contains(it) } -> 75
                            listOf("sports", "cricket", "news").any { t.contains(it) } -> 55
                            else -> 20
                        }
                    } else {
                        when {
                            listOf("multi", "dual", "hindi", "urdu", "dubbed", "bollywood", "pakistani").any { t.contains(it) } -> 100
                            listOf("trending", "popular", "latest", "4k", "movie", "drama").any { t.contains(it) } -> 60
                            else -> 10
                        }
                    }
                }
            )
            aggregatedHomePages.isEmpty() && lastFailure != null && !canRunStreamxAggregation -> lastFailure
            else -> repo?.getMainPage(1, null)
        }

        when (data) {
            is Resource.Success -> {
                try {
                    val spKeep = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                    val keepPreviousBatch = (spKeep?.getInt("loaded_provider_count", 15) ?: 15) > 15 && (spKeep?.getString("last_loaded_mode", "") == streamxMode)
                    spKeep?.edit()?.putString("last_loaded_mode", streamxMode)?.apply()
                    if (!keepPreviousBatch) if (streamxMode != lastStreamXLoadedMode) { expandable.clear(); lastStreamXLoadedMode = streamxMode }
                    val hindiRegex = Regex("(hindi|urdu|bollywood|dubbed|pakistani|indian|desi|ہندی|اردو|پاکستانی)", RegexOption.IGNORE_CASE)
                    val seenUrls = HashSet<String>()
                    val seenTitles = HashSet<String>()
                    val collectedSections = mutableListOf<Triple<Int, com.lagradost.cloudstream3.HomePageList, Boolean>>()

                    data.value.forEach { home ->
                        home?.items?.forEach { list ->
                            val activeModeNow = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                            ?.getString("home_mode", "AUTO") ?: "AUTO"
                        val kidsRegex = Regex("(cartoon|kids|anime|animation|doraemon|motu|patlu|ben 10|pokemon|tom and jerry|peppa|islamic|islam|prophet|quran|moral|bedtime|children|junior|nick|pogo|toon)", RegexOption.IGNORE_CASE)
                        val adultOrMovieExclude = Regex("(18\\+|adult|xxx|nsfw|erotic|bollywood|hollywood|horror|thriller|crime|slasher|murder|romance|full movie|hindi dubbed movie)", RegexOption.IGNORE_CASE)
                        val cardAdultRegex = Regex("""(nsfw|18\+|adult|xxx|porn|jav|hentai|erotic|f\*cked|fucked|sex|nude|uncensored|brazzers|playboy|xvideos|xnxx|pornhub|mms|viral|niks|ullu|kooku|altbalaji)""", RegexOption.IGNORE_CASE)
            val familySafeList = if (familyMode) {
                list.list.filter { itm ->
                    !cardAdultRegex.containsMatchIn(itm.name) && !cardAdultRegex.containsMatchIn(itm.url)
                }
            } else list.list
            val rowTitleLower = list.name.lowercase()
            val liveCountryFilter = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                ?.getString("live_plugin_country", "ALL") ?: "ALL"
            val modeFilteredList = when (activeModeNow) {
                "ROMANCE" -> if (familyMode) list.copy(list = emptyList()) else list.copy(list = list.list)
                else -> list.copy(list = familySafeList)
            }
                        val filteredList = context?.filterHomePageListByFilmQuality(modeFilteredList) ?: modeFilteredList
                            val dedupedItems = filteredList.list.filter { item ->
                                val normTitle = item.name.trim().lowercase()
                                val isNewUrl = seenUrls.add(item.url)
                                val isNewTitle = normTitle.isBlank() || seenTitles.add(normTitle)
                                isNewUrl && isNewTitle
                            }.sortedByDescending { item ->
                                if (hindiRegex.containsMatchIn(item.name)) 1 else 0
                            }
                            if (dedupedItems.isNotEmpty()) {
                                val titleMatch = hindiRegex.containsMatchIn(list.name)
                                val hindiItemCount = dedupedItems.count { hindiRegex.containsMatchIn(it.name) }
                                val priorityScore = (if (titleMatch) 100 else 0) + hindiItemCount
                                collectedSections.add(
                                    Triple(
                                        priorityScore,
                                        filteredList.copy(list = dedupedItems),
                                        home.hasNext
                                    )
                                )
                            }
                        }
                    }

                    collectedSections.sortedByDescending { it.first }.forEach { (_, sectionList, hasNext) ->
                        val existing = expandable[sectionList.name]
                        if (existing != null) {
                            expandable[sectionList.name] = ExpandableHomepageList(existing.list.copy(list = CopyOnWriteArrayList(existing.list.list + sectionList.list)), 1, hasNext)
                        } else {
                            expandable[sectionList.name] =
                                ExpandableHomepageList(
                                    sectionList.copy(
                                        list = CopyOnWriteArrayList(sectionList.list)
                                    ), 1, hasNext
                                )
                        }
                    }

                    val items = data.value.mapNotNull { it?.items }.flatten()


                    previewResponses.clear()
                    previewResponsesAdded.clear()

                    //val home = data.value
                    if (items.isNotEmpty()) {
                        val currentList =
                            items.shuffled().filter { it.list.isNotEmpty() }
                                .flatMap { it.list }
                                .distinctBy { it.url }.toList()

                        if (currentList.isNotEmpty()) {
                            val randomItems =
                                context?.filterSearchResultByFilmQuality(currentList.shuffled())
                                    ?: currentList.shuffled()

                            updatePreviewResponses(
                                previewResponses,
                                previewResponsesAdded,
                                randomItems,
                                3
                            )

                            _randomItems.postValue(randomItems)
                            currentShuffledList = randomItems
                        }
                    }
                    if (previewResponses.isEmpty()) {
                            _preview.postValue(Resource.Success(Pair(false, emptyList())))
                        } else {
                        _preview.postValue(Resource.Success((previewResponsesAdded.size < currentShuffledList.size) to previewResponses))
                    }
                    android.util.Log.d("StreamXHome", "Aggregation complete: mode=$streamxMode finalSections=${expandable.size}")
                        val finalExpandable: Map<String, ExpandableHomepageList> = if (streamxMode == "ADULT") {
                            val adultRx = Regex("""(?i)(nsfw|18\+|adult|xxx|porn|jav|hentai|erotic|gizli|kraptor|jasmin|passie|xy\s*mix|cam|sexy|uncensored|brazzers|playboy|xvideos|xnxx|pornhub|spankbang|redtube|youporn|strip|naughty|mms|viral|hot|desire)""")
                            val adultOnlyMap = expandable.filter { entry ->
                                val hpList = entry.value.list
                                adultRx.containsMatchIn(entry.key) ||
                                    adultRx.containsMatchIn(hpList.name) ||
                                    hpList.list.any { itm ->
                                        itm.type == com.lagradost.cloudstream3.TvType.NSFW ||
                                            adultRx.containsMatchIn(itm.name)
                                    }
                            }
                            adultOnlyMap.ifEmpty { expandable.toMap() }
                        } else {
                            val validMap = expandable.filter { it.value.list.list.isNotEmpty() }
                            val hindiRx = Regex("""(?i)(hindi|urdu|dual\s*audio|multi\s*audio|multi\s*lang|dubbed|bollywood|desi|pak|moviebox|vegamovies|hdhub|moviesmod)""")
                            val hindiFirst = validMap.filter { entry ->
                                val hpList = entry.value.list
                                hindiRx.containsMatchIn(entry.key) ||
                                    hindiRx.containsMatchIn(hpList.name) ||
                                    hpList.list.any { hindiRx.containsMatchIn(it.name) }
                            }
                            val remaining = validMap.filterKeys { it !in hindiFirst.keys }
                            (hindiFirst + remaining).ifEmpty { expandable.toMap() }
                        }
                        _page.postValue(Resource.Success(finalExpandable))
                } catch (e: Exception) {
                    _randomItems.postValue(emptyList())
                    logError(e)
                }
            }

            is Resource.Failure -> {
                @Suppress("UNNECESSARY_NOT_NULL_ASSERTION")
                _page.postValue(data!!)
                @Suppress("UNNECESSARY_NOT_NULL_ASSERTION")
                _preview.postValue(data!!)
            }

            else -> Unit
        }
        isCurrentlyLoadingName = null
    }

    fun click(callback: SearchClickCallback) {
        if (callback.action != SEARCH_ACTION_FOCUSED) {
            SearchHelper.handleSearchClickCallback(callback)
        }
    }

    private val _popup = MutableLiveData<Pair<ExpandableHomepageList, (() -> Unit)?>?>(null)
    val popup: LiveData<Pair<ExpandableHomepageList, (() -> Unit)?>?> = _popup

    fun popup(list: ExpandableHomepageList?, deleteCallback: (() -> Unit)? = null) {
        if (list == null)
            _popup.postValue(null)
        else
            _popup.postValue(list to deleteCallback)
    }

    private fun bookmarksUpdated(unused: Boolean) {
        reloadStored()
    }

    private fun afterPluginsLoaded(forceReload: Boolean) {
        loadAndCancel(DataStoreHelper.currentHomePage, forceReload)
    }

    private fun afterMainPluginsLoaded(unused: Boolean = false) {
        loadAndCancel(DataStoreHelper.currentHomePage, false)
    }

    private fun reloadHome(unused: Boolean = false) {
        loadAndCancel(DataStoreHelper.currentHomePage, true)
    }

    private fun reloadAccount(unused: Boolean = false) {
        _currentAccount.postValue(
            getCurrentAccount()
        )
    }

    init {
        MainActivity.bookmarksUpdatedEvent += ::bookmarksUpdated
        MainActivity.afterPluginsLoadedEvent += ::afterPluginsLoaded
        MainActivity.mainPluginsLoadedEvent += ::afterMainPluginsLoaded
        MainActivity.reloadHomeEvent += ::reloadHome
        MainActivity.reloadAccountEvent += ::reloadAccount
    }

    override fun onCleared() {
        MainActivity.bookmarksUpdatedEvent -= ::bookmarksUpdated
        MainActivity.afterPluginsLoadedEvent -= ::afterPluginsLoaded
        MainActivity.mainPluginsLoadedEvent -= ::afterMainPluginsLoaded
        MainActivity.reloadHomeEvent -= ::reloadHome
        MainActivity.reloadAccountEvent -= ::reloadAccount
        super.onCleared()
    }

    fun queryTextSubmit(query: String) {
        QuickSearchFragment.pushSearch(
            query,
            repo?.name?.let { arrayOf(it) })
    }

    fun queryTextChange(newText: String) {
        // do nothing
    }

    fun loadStoredData() {
        val list = EnumSet.noneOf(WatchType::class.java)
        DataStoreHelper.homeBookmarkedList.map { WatchType.fromInternalId(it) }.let {
            list.addAll(it)
        }
        loadStoredData(list)
    }

    fun reloadStored() {
        loadResumeWatching()
        loadStoredData()
    }

    fun click(load: LoadClickCallback) {
        loadResult(load.response.url, load.response.apiName, load.response.name, load.action)
    }

    // only save the key if it is from UI, as we don't want internal functions changing the setting
    fun loadAndCancel(
        preferredApiName: String?,
        forceReload: Boolean = true,
        fromUI: Boolean = false
    ) =
        ioSafe {
            //println("trying to load $preferredApiName")
            // Since plugins are loaded in stages this function can get called multiple times.
            // The issue with this is that the homepage may be fetched multiple times while the first request is loading
            // api?.let { expandable[it.name]?.list?.list?.isNotEmpty() } == true
            val currentPage = page.value

            // if we don't need to reload and we have a valid homepage or currently loading the same thing then return
            val currentLoading = isCurrentlyLoadingName
            if (!forceReload && (currentPage is Resource.Success && currentPage.value.isNotEmpty() || (currentLoading != null && currentLoading == preferredApiName))) {
                return@ioSafe
            }

            val streamxMode = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                ?.getString("home_mode", "AUTO") ?: "AUTO"
            val api = getApiFromNameNull(preferredApiName)
            if (streamxMode in setOf("AUTO", "KIDS", "ADULT") && (preferredApiName == null || preferredApiName == noneApi.name || preferredApiName == randomApi.name)) {
                android.util.Log.d("StreamXHome", "loadAndCancel routing preferredApiName=$preferredApiName to mode=$streamxMode")
                if (fromUI && preferredApiName == noneApi.name) DataStoreHelper.currentHomePage = noneApi.name
                loadAndCancel(noneApi)
            } else if (preferredApiName == noneApi.name) {
                // just set to random
                if (fromUI) DataStoreHelper.currentHomePage = noneApi.name
                loadAndCancel(noneApi)
            } else if (preferredApiName == randomApi.name) {
                // randomize the api, if none exist like if not loaded or not installed
                // then use nothing
                val validAPIs = context?.filterProviderByPreferredMedia()
                if (validAPIs.isNullOrEmpty()) {
                    loadAndCancel(noneApi)
                } else {
                    val apiRandom = validAPIs.random()
                    loadAndCancel(apiRandom)
                    if (fromUI) DataStoreHelper.currentHomePage = apiRandom.name
                }
            } else if (api == null) {
                // API is not found aka not loaded or removed, post the loading
                // progress if waiting for plugins, otherwise nothing
                if (PluginManager.loadedOnlinePlugins || PluginManager.isSafeMode()) {
                    loadAndCancel(noneApi)
                } else {
                    _page.postValue(Resource.Loading())
                    if (preferredApiName != null)
                        _apiName.postValue(preferredApiName)
                }
            } else {
                // if the api is found, then set it to it and save key
                if (fromUI) DataStoreHelper.currentHomePage = api.name
                loadAndCancel(api)
            }
            reloadAccount()
        }
}
