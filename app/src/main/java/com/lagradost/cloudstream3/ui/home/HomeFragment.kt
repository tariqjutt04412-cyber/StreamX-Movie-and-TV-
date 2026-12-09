package com.lagradost.cloudstream3.ui.home

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.net.toUri
import androidx.core.view.doOnLayout
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.lagradost.api.Log
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.APIHolder.getApiFromNameNull
import com.lagradost.cloudstream3.AllLanguagesName
import com.lagradost.cloudstream3.CommonActivity.showToast
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.databinding.FragmentHomeBinding
import com.lagradost.cloudstream3.databinding.HomeEpisodesExpandedBinding
import com.lagradost.cloudstream3.databinding.HomeSelectMainpageBinding
import com.lagradost.cloudstream3.databinding.TvtypesChipsBinding
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.mvvm.observe
import com.lagradost.cloudstream3.mvvm.observeNullable
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.ui.APIRepository.Companion.noneApi
import com.lagradost.cloudstream3.ui.APIRepository.Companion.randomApi
import com.lagradost.cloudstream3.ui.BaseFragment
import com.lagradost.cloudstream3.ui.account.AccountHelper.showAccountSelectLinear
import com.lagradost.cloudstream3.ui.account.AccountViewModel
import com.lagradost.cloudstream3.ui.search.SEARCH_ACTION_LOAD
import com.lagradost.cloudstream3.ui.search.SEARCH_ACTION_PLAY_FILE
import com.lagradost.cloudstream3.ui.search.SearchAdapter
import com.lagradost.cloudstream3.ui.search.SearchHelper.handleSearchClickCallback
import com.lagradost.cloudstream3.ui.setRecycledViewPool
import com.lagradost.cloudstream3.ui.settings.Globals.EMULATOR
import com.lagradost.cloudstream3.ui.settings.Globals.PHONE
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLandscape
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import com.lagradost.cloudstream3.utils.AppContextUtils.filterProviderByPreferredMedia
import com.lagradost.cloudstream3.utils.AppContextUtils.getApiProviderLangSettings
import com.lagradost.cloudstream3.utils.AppContextUtils.isNetworkAvailable
import com.lagradost.cloudstream3.utils.AppContextUtils.isRecyclerScrollable
import com.lagradost.cloudstream3.utils.AppContextUtils.loadSearchResult
import com.lagradost.cloudstream3.utils.AppContextUtils.openBrowser
import com.lagradost.cloudstream3.utils.AppContextUtils.ownHide
import com.lagradost.cloudstream3.utils.AppContextUtils.ownShow
import com.lagradost.cloudstream3.utils.AppContextUtils.setDefaultFocus
import com.lagradost.cloudstream3.utils.BackPressedCallbackHelper
import com.lagradost.cloudstream3.utils.BackPressedCallbackHelper.attachBackPressedCallback
import com.lagradost.cloudstream3.utils.BackPressedCallbackHelper.detachBackPressedCallback
import com.lagradost.cloudstream3.utils.Coroutines.ioSafe
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.EmptyEvent
import com.lagradost.cloudstream3.utils.SubtitleHelper.getFlagFromIso
import com.lagradost.cloudstream3.utils.TvChannelUtils
import com.lagradost.cloudstream3.utils.UIHelper.dismissSafe
import com.lagradost.cloudstream3.utils.UIHelper.fixSystemBarsPadding
import com.lagradost.cloudstream3.utils.UIHelper.getSpanCount
import com.lagradost.cloudstream3.utils.UIHelper.navigate
import com.lagradost.cloudstream3.utils.UIHelper.popupMenuNoIconsAndNoStringRes
import com.lagradost.cloudstream3.utils.UIHelper.toPx

private const val TAG = "HomeFragment"

class HomeFragment : BaseFragment<FragmentHomeBinding>(
    BindingCreator.Bind(FragmentHomeBinding::bind)
) {
    companion object {
        // Used for configuration changed events to fix any popups that are not attached to a fragment
        val configEvent = EmptyEvent()
        var currentSpan = 1

        private val errorProfilePics = listOf(
            R.drawable.monke_benene,
            R.drawable.monke_burrito,
            R.drawable.monke_coco,
            R.drawable.monke_cookie,
            R.drawable.monke_flusdered,
            R.drawable.monke_funny,
            R.drawable.monke_like,
            R.drawable.monke_party,
            R.drawable.monke_sob,
            R.drawable.monke_drink,
        )

        val errorProfilePic = errorProfilePics.random()

        fun Context.getDisplayName(apiName: String?): String? {
            return when (apiName) {
                noneApi.name -> getString(R.string.none)
                randomApi.name -> getString(R.string.home_random)
                else -> apiName
            }
        }

        //fun Activity.loadHomepageList(
        //    item: HomePageList,
        //    deleteCallback: (() -> Unit)? = null,
        //) {
        //    loadHomepageList(
        //        expand = HomeViewModel.ExpandableHomepageList(item, 1, false),
        //        deleteCallback = deleteCallback,
        //        expandCallback = null
        //    )
        //}

        // returns a BottomSheetDialog that will be hidden with OwnHidden upon hide, and must be saved to be able call ownShow in onCreateView

        fun Activity.loadHomepageList(
            expand: HomeViewModel.ExpandableHomepageList,
            deleteCallback: (() -> Unit)? = null,
            expandCallback: (suspend (String) -> HomeViewModel.ExpandableHomepageList?)? = null,
            dismissCallback: (() -> Unit),
        ): BottomSheetDialog {
            val context = this
            val bottomSheetDialogBuilder = BottomSheetDialog(context)
            val binding: HomeEpisodesExpandedBinding = HomeEpisodesExpandedBinding.inflate(
                bottomSheetDialogBuilder.layoutInflater,
                null,
                false
            )
            bottomSheetDialogBuilder.setContentView(binding.root)
            //val title = bottomSheetDialogBuilder.findViewById<TextView>(R.id.home_expanded_text)!!

            //title.findViewTreeLifecycleOwner().lifecycle.addObserver()

            val item = expand.list
            binding.homeExpandedText.text = item.name
            // val recycle =
            //    bottomSheetDialogBuilder.findViewById<AutofitRecyclerView>(R.id.home_expanded_recycler)!!
            //val titleHolder =
            //    bottomSheetDialogBuilder.findViewById<FrameLayout>(R.id.home_expanded_drag_down)!!

            // main {
            //(bottomSheetDialogBuilder.ownerActivity as androidx.fragment.app.FragmentActivity?)?.supportFragmentManager?.fragments?.lastOrNull()?.viewLifecycleOwner?.apply {
            //    println("GOT LIFE: lifecycle $this")
            //    this.lifecycle.addObserver(object : DefaultLifecycleObserver {
            //        override fun onResume(owner: LifecycleOwner) {
            //            super.onResume(owner)
            //            println("onResume!!!!")
            //            bottomSheetDialogBuilder?.ownShow()
            //        }

            //        override fun onStop(owner: LifecycleOwner) {
            //            super.onStop(owner)
            //            bottomSheetDialogBuilder?.ownHide()
            //        }
            //    })
            //}
            // }
            //val delete = bottomSheetDialogBuilder.home_expanded_delete
            binding.homeExpandedDelete.isGone = deleteCallback == null
            if (deleteCallback != null) {
                binding.homeExpandedDelete.setOnClickListener {
                    try {
                        val builder: AlertDialog.Builder = AlertDialog.Builder(context)
                        val dialogClickListener =
                            DialogInterface.OnClickListener { _, which ->
                                when (which) {
                                    DialogInterface.BUTTON_POSITIVE -> {
                                        deleteCallback.invoke()
                                        bottomSheetDialogBuilder.dismissSafe(this)
                                    }

                                    DialogInterface.BUTTON_NEGATIVE -> {}
                                }
                            }

                        builder.setTitle(R.string.clear_history)
                            .setMessage(
                                context.getString(R.string.delete_message).format(
                                    item.name
                                )
                            )
                            .setPositiveButton(R.string.delete, dialogClickListener)
                            .setNegativeButton(R.string.cancel, dialogClickListener)
                            .show().setDefaultFocus()
                    } catch (e: Exception) {
                        logError(e)
                        // ye you somehow fucked up formatting did you?
                    }
                }
            }
            binding.homeExpandedDragDown.setOnClickListener {
                bottomSheetDialogBuilder.dismissSafe(this)
            }


            // Span settings
            binding.homeExpandedRecycler.spanCount = context.getSpanCount(item.isHorizontalImages)
            binding.homeExpandedRecycler.setRecycledViewPool(SearchAdapter.sharedPool)
            binding.homeExpandedRecycler.adapter =
                SearchAdapter(binding.homeExpandedRecycler,item.isHorizontalImages) { callback ->
                    handleSearchClickCallback(callback)
                    if (callback.action == SEARCH_ACTION_LOAD || callback.action == SEARCH_ACTION_PLAY_FILE) {
                        bottomSheetDialogBuilder.ownHide() // we hide here because we want to resume it later
                        //bottomSheetDialogBuilder.dismissSafe(this)
                    }
                }.apply {
                    submitList(item.list)
                    hasNext = expand.hasNext
                }

            binding.homeExpandedRecycler.addOnScrollListener(object :
                RecyclerView.OnScrollListener() {
                var expandCount = 0
                val name = expand.list.name

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    super.onScrollStateChanged(recyclerView, newState)

                    val adapter = recyclerView.adapter
                    if (adapter !is SearchAdapter) return

                    val count = adapter.itemCount
                    val currentHasNext = adapter.hasNext
                    //!recyclerView.canScrollVertically(1)
                    if (!recyclerView.isRecyclerScrollable() && currentHasNext && expandCount != count) {
                        expandCount = count
                        ioSafe {
                            expandCallback?.invoke(name)?.let { newExpand ->
                                (recyclerView.adapter as? SearchAdapter?)?.apply {
                                    hasNext = newExpand.hasNext
                                    submitList(newExpand.list.list)
                                }
                            }
                        }
                    }
                }
            })

            val spanListener = Runnable {
                binding.homeExpandedRecycler.spanCount = context.getSpanCount(item.isHorizontalImages)
                // We want to rebind everything to update the UI, however we also want to avoid
                // any animations ect, this is the easiest way to do this, and the most correct
                @SuppressLint("NotifyDataSetChanged")
                binding.homeExpandedRecycler.adapter?.notifyDataSetChanged()
            }

            configEvent += spanListener

            bottomSheetDialogBuilder.setOnDismissListener {
                dismissCallback.invoke()
                configEvent -= spanListener
            }

            //(recycle.adapter as SearchAdapter).notifyDataSetChanged()

            bottomSheetDialogBuilder.show()
            return bottomSheetDialogBuilder
        }

        private fun getPairList(
            anime: Chip?,
            cartoons: Chip?,
            tvs: Chip?,
            docs: Chip?,
            movies: Chip?,
            asian: Chip?,
            livestream: Chip?,
            torrent: Chip?,
            nsfw: Chip?,
            others: Chip?,
        ): List<Pair<Chip?, List<TvType>>> {
            // This list should be same order as home screen to aid navigation
            return listOf(
                Pair(movies, listOf(TvType.Movie)),
                Pair(tvs, listOf(TvType.TvSeries)),
                Pair(anime, listOf(TvType.Anime, TvType.OVA, TvType.AnimeMovie)),
                Pair(asian, listOf(TvType.AsianDrama)),
                Pair(cartoons, listOf(TvType.Cartoon)),
                Pair(docs, listOf(TvType.Documentary)),
                Pair(livestream, listOf(TvType.Live)),
                Pair(torrent, listOf(TvType.Torrent)),
                Pair(nsfw, listOf(TvType.NSFW)),
                Pair(others, listOf(TvType.Others)),
            )
        }

        private fun getPairList(header: TvtypesChipsBinding) = getPairList(
            header.homeSelectAnime,
            header.homeSelectCartoons,
            header.homeSelectTvSeries,
            header.homeSelectDocumentaries,
            header.homeSelectMovies,
            header.homeSelectAsian,
            header.homeSelectLivestreams,
            header.homeSelectTorrents,
            header.homeSelectNsfw,
            header.homeSelectOthers
        )

        fun validateChips(header: TvtypesChipsBinding?, validTypes: List<TvType>) {
            if (header == null) return
            val pairList = getPairList(header)
            for ((button, types) in pairList) {
                val isValid = validTypes.any { types.contains(it) }
                button?.isVisible = isValid
            }
        }

        fun updateChips(header: TvtypesChipsBinding?, selectedTypes: List<TvType>) {
            if (header == null) return
            val pairList = getPairList(header)
            for ((button, types) in pairList) {
                button?.isChecked =
                    button.isVisible && selectedTypes.any { types.contains(it) }
            }
        }

        fun bindChips(
            header: TvtypesChipsBinding?,
            selectedTypes: List<TvType>,
            validTypes: List<TvType>,
            callback: (List<TvType>) -> Unit
        ) {
            bindChips(header, selectedTypes, validTypes, callback, null, null)
        }

        fun bindChips(
            header: TvtypesChipsBinding?,
            selectedTypes: List<TvType>,
            validTypes: List<TvType>,
            callback: (List<TvType>) -> Unit,
            nextFocusDown: Int?,
            nextFocusUp: Int?
        ) {
            if (header == null) return
            val pairList = getPairList(header)
            for ((button, types) in pairList) {
                val isValid = validTypes.any { types.contains(it) }
                button?.isVisible = isValid
                button?.isChecked = isValid && selectedTypes.any { types.contains(it) }
                button?.isFocusable = true
                if (isLayout(TV)) {
                    button?.isFocusableInTouchMode = true
                }

                if (nextFocusDown != null)
                    button?.nextFocusDownId = nextFocusDown

                if (nextFocusUp != null)
                    button?.nextFocusUpId = nextFocusUp

                button?.setOnCheckedChangeListener { _, _ ->
                    val list = ArrayList<TvType>()
                    for ((sbutton, vvalidTypes) in pairList) {
                        if (sbutton?.isChecked == true)
                            list.addAll(vvalidTypes)
                    }
                    callback(list)
                }
            }
        }

        fun Context.selectHomepage(selectedApiName: String?, callback: (String) -> Unit) {
            val validAPIs = filterProviderByPreferredMedia().toMutableList()

            validAPIs.add(0, randomApi)
            validAPIs.add(0, noneApi)
            //val builder: AlertDialog.Builder = AlertDialog.Builder(this)
            //builder.setView(R.layout.home_select_mainpage)
            val builder =
                BottomSheetDialog(this)

            builder.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            val binding: HomeSelectMainpageBinding = HomeSelectMainpageBinding.inflate(
                builder.layoutInflater,
                null,
                false
            )

            builder.setContentView(binding.root)
            builder.show()
            builder.let { dialog ->
                val isMultiLang = getApiProviderLangSettings().let { set ->
                    set.size > 1 || set.contains(AllLanguagesName)
                }
                //dialog.window?.setGravity(Gravity.BOTTOM)

                var currentApiName = selectedApiName

                var currentValidApis: MutableList<MainAPI> = mutableListOf()
                val preSelectedTypes = DataStoreHelper.homePreference.toMutableList()

                binding.cancelBtt.setOnClickListener {
                    dialog.dismissSafe()
                }

                binding.applyBtt.setOnClickListener {
                    if (currentApiName != selectedApiName) {
                        currentApiName?.let(callback)
                    }
                    dialog.dismissSafe()
                }

                var pinnedphashset = DataStoreHelper.pinnedProviders.toHashSet()

                val listView = dialog.findViewById<ListView>(R.id.listview1)

                val arrayAdapter = object : ArrayAdapter<String>(
                    this, R.layout.sort_bottom_single_provider_choice,
                    mutableListOf()
                ) {
                    override fun getView(
                        position: Int,
                        convertView: View?,
                        parent: ViewGroup
                    ): View {
                        val view = convertView ?: LayoutInflater.from(context)
                            .inflate(R.layout.sort_bottom_single_provider_choice, parent, false)
                        val titleText = view.findViewById<TextView>(R.id.text1)
                        val pinIcon = view.findViewById<ImageView>(R.id.pinicon)
                        val settingsIcon = view.findViewById<ImageView>(R.id.action_settings)

                        val name = getItem(position)
                        titleText?.text = name
                        val providerApi = currentValidApis[position]
                        val isPinned =
                            pinnedphashset.contains(providerApi.name)
                        pinIcon.visibility = if (isPinned) View.VISIBLE else View.GONE

                        val pluginInstance = providerApi.sourcePlugin?.let { PluginManager.plugins[it] } as? Plugin
                        val isDownloadedPluginWithSettings = pluginInstance?.openSettings != null && !isLayout(TV)

                        settingsIcon.visibility = if (isDownloadedPluginWithSettings) View.VISIBLE else View.GONE
                        if (isDownloadedPluginWithSettings) {
                            settingsIcon.setOnClickListener {
                                try {
                                    val activityContext = it.context.getActivity() ?: it.context
                                    pluginInstance.openSettings?.invoke(activityContext)
                                } catch (e: Throwable) {
                                    logError(e)
                                }
                            }
                        }

                        return view
                    }
                }
                listView?.adapter = arrayAdapter
                listView?.choiceMode = AbsListView.CHOICE_MODE_SINGLE

                listView?.setOnItemClickListener { _, _, i, _ ->
                    if (currentValidApis.isNotEmpty()) {
                        currentApiName = currentValidApis[i].name
                        //to switch to apply simply remove this
                        currentApiName.let(callback)
                        dialog.dismissSafe()
                    }
                }

                fun updateList() {
                    DataStoreHelper.homePreference = preSelectedTypes
                    val pinnedp = DataStoreHelper.pinnedProviders.toList()
                    pinnedphashset = pinnedp.toHashSet()
                    arrayAdapter.clear()
                    val sortedApis = validAPIs
                        .filter {
                            val isPinned = pinnedphashset.contains(it.name)

                            // Hide pinned NSFW when NSFW not selected. NSFW is distracting when not chosen.
                            if (isPinned && !preSelectedTypes.contains(TvType.NSFW)) {
                                if (it.supportedTypes.all { type -> type == TvType.NSFW }) return@filter false
                            }

                            it.hasMainPage && (isPinned || it.supportedTypes.any(
                                preSelectedTypes::contains
                            ))
                        }
                        .sortedBy { it.name.lowercase() }

                    val sortedApiMap = LinkedHashMap<String, MainAPI>().apply {
                        sortedApis.forEach { put(it.name, it) }
                    }

                    val pinnedApis = pinnedp.asReversed().mapNotNull { name ->
                        sortedApiMap[name]
                    }

                    val remainingApis = sortedApis.filterNot { pinnedphashset.contains(it.name) }

                    currentValidApis = mutableListOf<MainAPI>().apply {
                        addAll(validAPIs.take(2))
                        addAll(pinnedApis)
                        addAll(remainingApis)
                    }

                    val names = currentValidApis.map {
                        val displayName = getDisplayName(it.name)
                        if (isMultiLang) "${getFlagFromIso(it.lang)?.plus(" ") ?: ""}$displayName" else displayName
                    }
                    val index = currentValidApis.map { it.name }.indexOf(currentApiName)
                    listView?.setItemChecked(index, true)
                    arrayAdapter.addAll(names)
                    arrayAdapter.notifyDataSetChanged()
                }
                // pin provider on hold
                listView?.setOnItemLongClickListener { _, _, i, _ ->
                    if (currentValidApis.isNotEmpty() && i > 1) {
                        val pinnedp = DataStoreHelper.pinnedProviders.toMutableList()
                        val thisapi = currentValidApis[i].name
                        if (pinnedp.contains(thisapi)) {
                            pinnedp.remove(thisapi)
                        } else {
                            pinnedp.add(thisapi)
                        }
                        DataStoreHelper.pinnedProviders = pinnedp.toTypedArray()
                        updateList()
                    }
                    true
                }

                bindChips(
                    binding.tvtypesChipsScroll.tvtypesChips,
                    preSelectedTypes,
                    validAPIs.flatMap { it.supportedTypes }.distinct()
                ) { list ->
                    preSelectedTypes.clear()
                    preSelectedTypes.addAll(list)
                    updateList()
                }
                updateList()
            }
        }
    }

    private val homeViewModel: HomeViewModel by activityViewModels()
    private val accountViewModel: AccountViewModel by activityViewModels()

    fun addMovies(cards: List<SearchResponse>) {
        val ctx = context ?: run {
            Log.e(TAG, "Context is null, aborting addMovies")
            return
        }

        try {
            val existingId = TvChannelUtils.getChannelId(ctx, getString(R.string.app_name))
            if (existingId != null) {
                Log.d(TAG, "Channel ID: $existingId")

                val programCards = cards

                TvChannelUtils.addPrograms(
                    context = ctx,
                    channelId = existingId,
                    items = programCards
                )
            } else {
                Log.d(TAG, "Channel does not exist")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error adding movies: $e")
        }
    }

    private fun deleteAll() {
        val ctx = context ?: run {
            Log.e(TAG, "Context is null, aborting deleteAll")
            return
        }

        try {
            val existingId = TvChannelUtils.getChannelId(ctx, getString(R.string.app_name))
            if (existingId != null) {
                Log.d(TAG, "Channel ID: $existingId")
                TvChannelUtils.deleteStoredPrograms(ctx)
            } else {
                Log.d(TAG, "Channel does not exist")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting programs: ${e.message}")
        }
    }

    override fun pickLayout(): Int? =
        if (isLayout(PHONE)) R.layout.fragment_home else R.layout.fragment_home_tv

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        bottomSheetDialog?.ownShow()
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onDestroyView() {
        (activity as? ComponentActivity)?.detachBackPressedCallback("HomeFragment_BackPress")
        bottomSheetDialog?.ownHide()
        super.onDestroyView()
    }

    private val apiChangeClickListener = View.OnClickListener { view ->
        activity?.let { act -> com.lagradost.cloudstream3.streamx.StreamXDockManager.showHomeHubMenu(act) }
        /*val validAPIs = view.context?.filterProviderByPreferredMedia()?.toMutableList() ?: mutableListOf()

        validAPIs.add(0, randomApi)
        validAPIs.add(0, noneApi)
        view.popupMenuNoIconsAndNoStringRes(validAPIs.mapIndexed { index, api -> Pair(index, api.name) }) {
            homeViewModel.loadAndCancel(validAPIs[itemId].name)
        }*/
    }

    private var currentApiName: String? = null
    private var toggleRandomButton = false

    private var bottomSheetDialog: BottomSheetDialog? = null

    var lastSavedHomepage: String? = null

    fun saveHomepageToTV(page: Map<String, HomeViewModel.ExpandableHomepageList>) {
        // No need to update for phone
        if (isLayout(PHONE)) {
            return
        }
        val (name, data) = page.entries.firstOrNull() ?: return
        // Modifying homepage is an expensive operation, and therefore we avoid it at all cost
        if (name == lastSavedHomepage) {
            return
        }
        Log.i(TAG, "Adding programs $name to TV")
        lastSavedHomepage = name
        ioSafe {
            // empty the channel
            deleteAll()
            // insert the program from first array
            addMovies(data.list.list)
        }
    }

    override fun fixLayout(view: View) {
        fixSystemBarsPadding(
            view,
            padTop = false,
            padBottom = isLandscape(),
            padLeft = isLayout(TV or EMULATOR)
        )

        // Fix grid
        configEvent.invoke()
    }

    @SuppressLint("SetTextI18n")
    override fun onBindingCreated(binding: FragmentHomeBinding) {
        context?.let { HomeChildItemAdapter.updatePosterSize(it) }
        (activity as? ComponentActivity)?.attachBackPressedCallback("HomeFragment_BackPress") {
            handleTvBackPress(this)
        }
        binding.apply {
            //homeChangeApiLoading.setOnClickListener(apiChangeClickListener)
            //homeChangeApiLoading.setOnClickListener(apiChangeClickListener)
            homeApiFab.setOnClickListener(apiChangeClickListener)
            homeApiFab.setOnLongClickListener {
                if (currentApiName == noneApi.name) return@setOnLongClickListener false
                homeViewModel.loadAndCancel(currentApiName, forceReload = false, fromUI = true)
                showToast(R.string.action_reload, Toast.LENGTH_SHORT)
                true
            }
            homeChangeApi.setOnClickListener(apiChangeClickListener)
            homeSwitchAccount.setOnClickListener {
                activity?.showAccountSelectLinear()
            }

            val homeMasterAdapter = HomeParentItemAdapterPreview(
                homeViewModel, accountViewModel
            )
            homeMasterRecycler.setRecycledViewPool(ParentItemAdapter.sharedPool)
            homeMasterRecycler.adapter = homeMasterAdapter
        homeMasterRecycler.setItemViewCacheSize(16)
        homeMasterRecycler.itemAnimator = null
        try {
            if (homeMasterRecycler.getTag(0x5354524D) == null) {
                homeMasterRecycler.setTag(0x5354524D, true)
                homeMasterRecycler.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
                    private var isAutoLoadingMore = false
                    override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                        if (dy <= 0 || isAutoLoadingMore) return
                        val lm = recyclerView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager
                        val nearBottom = if (lm != null && lm.itemCount > 0) lm.findLastVisibleItemPosition() >= lm.itemCount - 3 else !recyclerView.canScrollVertically(1)
                        if (nearBottom) {
                            val sp = requireContext().getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                            val mode = sp.getString("home_mode", "AUTO") ?: "AUTO"
                            val hasMore = sp.getBoolean("has_more_providers", false)
                            val loaded = sp.getInt("loaded_provider_count", 15)
                            val total = sp.getInt("total_eligible_providers", 0)
                            if (mode in setOf("AUTO", "KIDS", "ADULT") && hasMore && loaded < total) {
                                isAutoLoadingMore = true
                                android.widget.Toast.makeText(requireContext(), "Loading more sources ($loaded/$total)...", android.widget.Toast.LENGTH_SHORT).show()
                                sp.edit().putBoolean("load_next_batch_flag", true).apply()
                                homeViewModel.loadAndCancel(homeViewModel.apiName.value ?: noneApi.name, forceReload = false, fromUI = true)
                                recyclerView.postDelayed({ isAutoLoadingMore = false }, 3500L)
                            }
                        }
                    }
                })
            }
        } catch (_: Throwable) {}

            homeApiFab.isVisible = isLayout(PHONE)
        context?.let { com.lagradost.cloudstream3.streamx.StreamXDockManager.ensureAutoLoaded(it, homeViewModel) }

            homePreviewReloadProvider.setOnClickListener {
                homeViewModel.loadAndCancel(
                    homeViewModel.apiName.value ?: noneApi.name,
                    forceReload = false,
                    fromUI = true
                )
                showToast(R.string.action_reload, Toast.LENGTH_SHORT)
            }

            homePreviewSearchButton.setOnClickListener { _ ->
                // Open blank screen.
                homeViewModel.queryTextSubmit("")
            }

            homePreviewSettingsButton.setOnClickListener { view ->
                val apiName = homeViewModel.apiName.value
                val plugin = APIHolder.getApiFromNameNull(apiName)
                    ?.sourcePlugin?.let { PluginManager.plugins[it] } as? Plugin
                val openSettings = plugin?.openSettings
                if (openSettings != null) {
                    try {
                        val activityContext = view.context.getActivity() ?: view.context
                        openSettings.invoke(activityContext)
                    } catch (e: Throwable) {
                        logError(e)
                    }
                }
            }

            // Load value for toggling Tv layout real time clock. Hide by default at startup
            // set visibility first, to apply a scroll effect later
            context?.let {
                if (isLayout(TV)) {
                    val settingsManager = PreferenceManager.getDefaultSharedPreferences(it)
                    val toggleClock =
                        settingsManager.getBoolean(
                            getString(R.string.tv_layout_clock_key),
                            false
                        )
                    binding.homeClock.isVisible = toggleClock
                } else {
                    binding.homeClock.isVisible = false
                }
            }


            var streamxBannerAutoSlideStarted = false
        if (!streamxBannerAutoSlideStarted) {
            streamxBannerAutoSlideStarted = true
            val bannerHandler = android.os.Handler(android.os.Looper.getMainLooper())
            val bannerRunnable = object : Runnable {
                override fun run() {
                    try {
                        if (isAdded && view != null) {
                            val rv = view?.findViewById<RecyclerView>(R.id.home_preview_viewpager)
                                ?: view?.findViewById<RecyclerView>(R.id.home_master_recycler)
                            if (rv != null && rv.id == R.id.home_preview_viewpager) {
                                val count = rv.adapter?.itemCount ?: 0
                                if (count > 1) {
                                    val lm = rv.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager
                                    val cur = lm?.findFirstVisibleItemPosition() ?: 0
                                    val next = if (cur + 1 >= count) 0 else cur + 1
                                    rv.smoothScrollToPosition(next)
                                }
                            }
                        }
                    } catch (_: Throwable) {}
                    bannerHandler.postDelayed(this, 4200L)
                }
            }
            bannerHandler.postDelayed(bannerRunnable, 4200L)
        }
        var streamxHindiDefaultSelected = false
        if (!streamxHindiDefaultSelected) {
            streamxHindiDefaultSelected = true
            view?.postDelayed({
                try {
                    val apis = com.lagradost.cloudstream3.APIHolder.apis
                    val hindiRx = Regex("""(?i)(moviebox|vegamovies|hdhub|moviesmod|bolly|hindi|desi|multi|dual|filmy|mkvcine)""")
                    val bestHindi = apis.firstOrNull { api ->
                        api.hasMainPage && hindiRx.containsMatchIn(api.name)
                    } ?: apis.firstOrNull { api ->
                        api.hasMainPage && !api.name.contains("JKAnime", ignoreCase = true) && !api.name.contains("Anime", ignoreCase = true)
                    }
                    if (bestHindi != null) {
                        val cur = com.lagradost.cloudstream3.utils.DataStoreHelper.currentHomePage
                        val hMode = context?.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)?.getString("home_mode", "AUTO") ?: "AUTO"
                    if (hMode == "AUTO" && (cur.isNullOrBlank() || cur.contains("JKAnime", ignoreCase = true))) {
                            homeViewModel.loadAndCancel(bestHindi.name, forceReload = false)
                        }
                    }
                } catch (_: Throwable) {}
            }, 900L)
        }
        var streamxCleanStaticHeaderBanner = true
        if (streamxCleanStaticHeaderBanner) {
            view?.post {
                try {
                    val rootVg = view as? android.view.ViewGroup ?: return@post
                    if (rootVg.tag == "streamx_clean_banner_v2") return@post
                    rootVg.tag = "streamx_clean_banner_v2"

                    fun findMainPoster(vg: android.view.ViewGroup): Pair<android.widget.ImageView?, android.widget.TextView?> {
                        var poster: android.widget.ImageView? = null
                        var title: android.widget.TextView? = null
                        for (i in 0 until vg.childCount) {
                            val ch = vg.getChildAt(i)
                            val idName = try { resources.getResourceEntryName(ch.id) } catch (_: Throwable) { "" }
                            if (ch is android.widget.ImageView && idName.contains("poster")) poster = ch
                            if (ch is android.widget.TextView && (idName.contains("title") || idName.contains("name"))) title = ch
                            if (ch is android.view.ViewGroup && (poster == null || title == null)) {
                                val sub = findMainPoster(ch)
                                if (poster == null) poster = sub.first
                                if (title == null) title = sub.second
                            }
                        }
                        return Pair(poster, title)
                    }

                    val featured = listOf(
                        Pair("Pushpa 2: The Rule (Hindi HD)", "https://image.tmdb.org/t/p/w780/7WsyChQLEftFiDOVTGkv3hFpyyt.jpg"),
                        Pair("Chhaava (2025 Hindi Full HD)", "https://image.tmdb.org/t/p/w780/417tYZ4XUyJrtyZXj7HpvWf1E8f.jpg"),
                        Pair("Kalki 2898 AD (Hindi Dubbed)", "https://image.tmdb.org/t/p/w780/rstcAnBeTkNQLoWB0tZR6JtIZso.jpg"),
                        Pair("Stree 2 (Bollywood Hindi HD)", "https://image.tmdb.org/t/p/w780/e807jDKiFcntZS32ze88X6I96Un.jpg"),
                        Pair("Jawan (Hindi Extended Cut)", "https://image.tmdb.org/t/p/w780/jFt1gS4BGHlK8xt76Y81Alp4dbt.jpg")
                    )

                    val (posterIv, titleTv) = findMainPoster(rootVg)
                    if (posterIv != null) {
                        var idx = 0
                        fun applySlide(i: Int) {
                            val item = featured[i]
                            titleTv?.text = item.first
                            Thread {
                                try {
                                    val conn = (java.net.URL(item.second).openConnection() as java.net.HttpURLConnection).apply {
                                        connectTimeout = 5000
                                        readTimeout = 5000
                                    }
                                    val bmp = android.graphics.BitmapFactory.decodeStream(conn.inputStream)
                                    if (bmp != null && isAdded) {
                                        posterIv.post { posterIv.setImageBitmap(bmp) }
                                    }
                                } catch (_: Throwable) {}
                            }.start()
                        }
                        applySlide(0)

                        val openBannerMovie = android.view.View.OnClickListener {
                            val q = featured[idx].first.substringBefore(" (").trim()
                            try {
                                val nav = androidx.navigation.Navigation.findNavController(requireActivity(), com.lagradost.cloudstream3.R.id.nav_host_fragment)
                                val b = android.os.Bundle().apply { putString("search", q) }
                                nav.navigate(com.lagradost.cloudstream3.R.id.navigation_search, b)
                            } catch (_: Throwable) {}
                        }
                        posterIv.setOnClickListener(openBannerMovie)
                        for (i in 0 until rootVg.childCount) {
                            val child = rootVg.getChildAt(i)
                            if (child is android.widget.TextView && child.text?.toString()?.contains("Play", true) == true) {
                                child.setOnClickListener(openBannerMovie)
                            }
                        }

                        // Gentle 6-second cycle that cleanly stops when leaving HomeFragment (ZERO millisecond flicker)
                        val handler = android.os.Handler(android.os.Looper.getMainLooper())
                        val task = object : Runnable {
                            override fun run() {
                                if (isAdded && view != null && posterIv.isAttachedToWindow) {
                                    idx = (idx + 1) % featured.size
                                    applySlide(idx)
                                    handler.postDelayed(this, 6000L)
                                }
                            }
                        }
                        handler.postDelayed(task, 6000L)
                    }
                } catch (_: Throwable) {}
            }
        }
        var streamxLiveTv2PluginsHub = false
        if (streamxLiveTv2PluginsHub) {
            view?.post {
                try {
                    val rootVg = view as? android.view.ViewGroup ?: return@post
                    if (rootVg.findViewWithTag<android.view.View>("streamx_livetv2_btn") != null) return@post
                    val ctx = requireContext()
                    val density = resources.displayMetrics.density
                    fun dp(v: Int) = (v * density).toInt()

                    val live2Btn = android.widget.TextView(ctx).apply {
                        tag = "streamx_livetv2_btn"
                        text = "📡 Live TV 2 (Plugins)"
                        setTextColor(0xFFFFFFFF.toInt())
                        textSize = 12.5f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setPadding(dp(14), dp(9), dp(14), dp(9))
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(0xFF111827.toInt())
                            cornerRadius = dp(22).toFloat()
                            setStroke(dp(1), 0xFF22C55E.toInt())
                        }
                        elevation = dp(8).toFloat()
                        layoutParams = android.widget.FrameLayout.LayoutParams(
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.START
                            leftMargin = dp(14)
                            bottomMargin = dp(74)
                        }
                    }

                    live2Btn.setOnClickListener {
                        try {
                            val liveApis = com.lagradost.cloudstream3.APIHolder.apis.filter { api ->
                                !api.supportedTypes.contains(com.lagradost.cloudstream3.TvType.NSFW) && (
                                    api.supportedTypes.contains(com.lagradost.cloudstream3.TvType.Live) ||
                                    api.name.contains("tv", ignoreCase = true) ||
                                    api.name.contains("live", ignoreCase = true) ||
                                    api.name.contains("iptv", ignoreCase = true) ||
                                    api.name.contains("channel", ignoreCase = true) ||
                                    api.name.contains("pakistan", ignoreCase = true) ||
                                    api.name.contains("sports", ignoreCase = true)
                                )
                            }.sortedByDescending { api ->
                                val n = api.name.lowercase()
                                when {
                                    n.contains("pakistan") || n.contains("pk") || n.contains("urdu") -> 100
                                    n.contains("hindi") || n.contains("india") -> 85
                                    n.contains("live") || n.contains("tv") -> 60
                                    else -> 20
                                }
                            }

                            if (liveApis.isEmpty()) {
                                android.widget.Toast.makeText(ctx, "لائیو ٹی وی پلگ انز لوڈ ہو رہے ہیں، چند سیکنڈ بعد دوبارہ دبائیں", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                val names = liveApis.map { "📺 ${it.name} (${it.lang.uppercase()})" }.toTypedArray()
                                android.app.AlertDialog.Builder(ctx)
                                    .setTitle("📡 Live TV 2 — تمام لائیو چینل پلگ انز")
                                    .setItems(names) { _, which ->
                                        val chosen = liveApis[which]
                                        com.lagradost.cloudstream3.CloudStreamApp.setKey("home_api_used", chosen.name); homeViewModel.loadAndCancel(chosen.name)
                                        try {
                                            val nav = androidx.navigation.Navigation.findNavController(requireActivity(), com.lagradost.cloudstream3.R.id.nav_host_fragment)
                                            val b = android.os.Bundle().apply { putString("search", chosen.name) }
                                            nav.navigate(com.lagradost.cloudstream3.R.id.navigation_search, b)
                                        } catch (_: Throwable) {}
                                    }
                                    .setNegativeButton("بند کریں", null)
                                    .show()
                            }
                        } catch (_: Throwable) {}
                    }

                    rootVg.addView(live2Btn)

                    // Fixed-slot 18+ button: Appears ONLY when Admin enables allow18Plus; never shifts Auto (All) or Live TV order
                    var streamxFixed18PlusSlotBtn = false
                    if (streamxFixed18PlusSlotBtn && rootVg.findViewWithTag<android.view.View>("streamx_18plus_slot_btn") == null) {
                        val allow18 = ctx.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                            .getBoolean("allow18Plus", false)
                        val adultSlotBtn = android.widget.TextView(ctx).apply {
                            tag = "streamx_18plus_slot_btn"
                            text = "🔞 18+"
                            setTextColor(0xFFFFFFFF.toInt())
                            textSize = 12.5f
                            setTypeface(null, android.graphics.Typeface.BOLD)
                            setPadding(dp(14), dp(9), dp(14), dp(9))
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(0xFF7F1D1D.toInt())
                                cornerRadius = dp(22).toFloat()
                                setStroke(dp(1), 0xFFEF4444.toInt())
                            }
                            elevation = dp(8).toFloat()
                            visibility = if (allow18) android.view.View.VISIBLE else android.view.View.GONE
                            layoutParams = android.widget.FrameLayout.LayoutParams(
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                gravity = android.view.Gravity.BOTTOM or android.view.Gravity.START
                                leftMargin = dp(14)
                                bottomMargin = dp(116)
                            }
                        }

                        adultSlotBtn.setOnClickListener {
                            val stillAllowed = ctx.getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                                .getBoolean("allow18Plus", false)
                            if (!stillAllowed) {
                                adultSlotBtn.visibility = android.view.View.GONE
                                return@setOnClickListener
                            }
                            val nsfwApis = com.lagradost.cloudstream3.APIHolder.apis.filter { api ->
                                api.supportedTypes.contains(com.lagradost.cloudstream3.TvType.NSFW) ||
                                api.name.contains("18+", ignoreCase = true) ||
                                api.name.contains("Adult", ignoreCase = true)
                            }
                            if (nsfwApis.isEmpty()) {
                                android.widget.Toast.makeText(ctx, "18+ سیکشن فعال ہے — سرچ میں تلاش کریں", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                val names = nsfwApis.map { "🔞 ${it.name}" }.toTypedArray()
                                android.app.AlertDialog.Builder(ctx)
                                    .setTitle("🔞 18+ Section")
                                    .setItems(names) { _, which ->
                                        val chosen = nsfwApis[which]
                                        com.lagradost.cloudstream3.CloudStreamApp.setKey("home_api_used", chosen.name); homeViewModel.loadAndCancel(chosen.name)
                                        try {
                                            val nav = androidx.navigation.Navigation.findNavController(requireActivity(), com.lagradost.cloudstream3.R.id.nav_host_fragment)
                                            val b = android.os.Bundle().apply { putString("search", chosen.name) }
                                            nav.navigate(com.lagradost.cloudstream3.R.id.navigation_search, b)
                                        } catch (_: Throwable) {}
                                    }
                                    .setNegativeButton("بند کریں", null)
                                    .show()
                            }
                        }
                        rootVg.addView(adultSlotBtn)
                    }
                } catch (_: Throwable) {}
            }
        }
        homeMasterRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (isLayout(PHONE)) {
                        // Fab is only relevant to Phone
                        if (dy > 0) { //check for scroll down
                            homeApiFab.shrink() // hide
                            homeRandom.shrink()
                        } else if (dy < -5) {
                            if (isLayout(PHONE)) {
                                homeApiFab.extend() // show
                                homeRandom.extend()
                            }
                        }
                    } else {
                        // Header scrolling is only relevant to TV/Emulator

                        val view = recyclerView.findViewHolderForAdapterPosition(0)?.itemView
                        val scrollParent = binding.homeApiHolder

                        if (view == null) {
                            // The first view is not visible, so we can assume we have scrolled past it
                            scrollParent.isVisible = false
                        } else {
                            // A bit weird, but this is a major limitation we are working around here
                            // 1. We cant have a real parent to the recyclerview as android cant layout that without lagging
                            // 2. We cant put the view in the recyclerview, as it should always be shown
                            // 3. We cant mirror the view in the recyclerview as then it causes focus issues when swaping out the mirror view
                            //
                            // This means that if we want to have a parent view to the recyclerview we are out of luck
                            // Instead this uses getLocationInWindow to calculate how much the view should be scrolled
                            // as recyclerView has no scrollY (always 0)
                            //
                            // Then it manually "scrolls" it to the correct position
                            //
                            // Hopefully getLocationInWindow acts correctly on all devices
                            val rect = IntArray(2)
                            view.getLocationInWindow(rect)
                            scrollParent.isVisible = true
                            scrollParent.translationY = rect[1].toFloat() - 60.toPx

                            // Move the TV layout real time clock out of the way too
                            // We check if we have the correct layout and if the clock is enabled
                            if(isLayout(TV) && binding.homeClock.isVisible) {
                                val scrollParent = binding.homeClock

                                val rect = IntArray(2)
                                view.getLocationInWindow(rect)
                                scrollParent.isVisible = true
                                scrollParent.translationY = rect[1].toFloat() - 60.toPx
                            }
                        }
                    }
                    super.onScrolled(recyclerView, dx, dy)
                    updateTvRailFocus()
                }
            })

            homeMasterRecycler.doOnLayout { updateTvRailFocus() }

        }

        //Load value for toggling Random button. Hide at startup
        context?.let {
            val settingsManager = PreferenceManager.getDefaultSharedPreferences(it)
            toggleRandomButton =
                settingsManager.getBoolean(
                    getString(R.string.random_button_key),
                    false
                )
            binding.homeRandom.visibility = View.GONE
            binding.homeRandomButtonTv.visibility = View.GONE
        }

        observe(homeViewModel.apiName) { apiName ->
            currentApiName = apiName
            val displayApiName = context?.getDisplayName(apiName) ?: apiName
            binding.apply {
                val hubLabel = context?.let { com.lagradost.cloudstream3.streamx.StreamXDockManager.getCurrentModeLabel(it) } ?: "⚡ Auto"
                homeApiFab.text = hubLabel
                homeChangeApi.text = hubLabel
                homePreviewReloadProvider.isGone = true; try { binding.homePreviewViewpager.visibility = android.view.View.GONE; binding.homePreviewDots.visibility = android.view.View.GONE } catch (_: Throwable) {}
                homePreviewSearchButton.isGone = (apiName == noneApi.name)
            }
        }

        observe(homeViewModel.page) { data ->
            binding.apply {
                if (isLayout(TV or EMULATOR)) {
                    val plugin = APIHolder.getApiFromNameNull(homeViewModel.apiName.value)
                        ?.sourcePlugin?.let { PluginManager.plugins[it] } as? Plugin
                    homePreviewSettingsButton.isGone = plugin?.openSettings == null
                }
                
                when (data) {
                    is Resource.Success -> {
                        val d = data.value
                        (homeMasterRecycler.adapter as? ParentItemAdapter)?.submitList(d.values.map {
                            it.copy(
                                list = it.list.copy(list = it.list.list.toMutableList())
                            )
                        })

                        saveHomepageToTV(d)

                        homeLoading.isVisible = false
                        homeLoadingError.isVisible = false
                        homeMasterRecycler.isVisible = true
                        homeLoadingShimmer.stopShimmer()

                        //home_loaded?.isVisible = true
                        if (toggleRandomButton) {
                            val distinct = d.values
                                .flatMap { it.list.list }
                                .distinctBy { it.url }
                            val hasItems = distinct.isNotEmpty()
                            val isPhone = isLayout(PHONE)
                            val randomClickListener = View.OnClickListener {
                                distinct.randomOrNull()?.let { activity.loadSearchResult(it) }
                            }

                            homeRandom.isVisible = isPhone && hasItems
                            homeRandom.setOnClickListener(randomClickListener)
                            homeRandomButtonTv.isVisible = !isPhone && hasItems
                            homeRandomButtonTv.setOnClickListener(randomClickListener)
                        } else {
                            homeRandom.isGone = true
                            homeRandomButtonTv.isGone = true
                        }
                    }
                    //Open browser directly, without a menu.
                    is Resource.Failure -> {
                        homeLoadingShimmer.stopShimmer()
                        homeReloadConnectionerror.setOnClickListener(apiChangeClickListener)
                        homeReloadConnectionOpenInBrowser.setOnClickListener {
                            val currentApi = currentApiName?.let { getApiFromNameNull(it) }
                                ?: homeViewModel.apiName.value?.let { getApiFromNameNull(it) }
                            val mainUrl = currentApi?.mainUrl
                            if (!mainUrl.isNullOrBlank()) {
                                context?.openBrowser(mainUrl)
                            }
                        }

                        homeLoading.isVisible = false
                        homeLoadingError.isVisible = true
                        homeMasterRecycler.isInvisible = true

                        // Based on https://github.com/recloudstream/cloudstream/pull/1438
                        val hasNoNetworkConnection = context?.isNetworkAvailable() == false
                        val isNetworkError = data.isNetworkError

                        // Show the downloads button if we have any sort of network shenanigans
                        homeReloadConnectionGoToDownloads.isVisible =
                            hasNoNetworkConnection || isNetworkError

                        // Only hide the open in browser button if we know this is not network shenanigans related to cs3
                        homeReloadConnectionOpenInBrowser.isGone = hasNoNetworkConnection

                        resultErrorText.text = if (hasNoNetworkConnection) {
                            getString(R.string.no_internet_connection)
                        } else {
                            data.errorString
                        }

                        homeReloadConnectionGoToDownloads.setOnClickListener {
                            activity.navigate(R.id.navigation_downloads)
                        }

                        (homeMasterRecycler.adapter as? ParentItemAdapter)?.apply {
                            submitList(null)
                            clearState()
                        }
                    }

                    is Resource.Loading -> {
                        homeLoadingShimmer.startShimmer()
                        homeLoading.isVisible = true
                        homeLoadingError.isVisible = false
                        homeMasterRecycler.isInvisible = true
                        (homeMasterRecycler.adapter as? ParentItemAdapter)?.apply {
                            submitList(null)
                            clearState()
                        }
                        //home_loaded?.isVisible = false
                    }
                }
            }
        }

        observeNullable(homeViewModel.popup) { item ->
            if (item == null) {
                bottomSheetDialog?.dismissSafe()
                bottomSheetDialog = null
                return@observeNullable
            }

            // don't recreate
            if (bottomSheetDialog != null) {
                return@observeNullable
            }

            val (items, delete) = item

            bottomSheetDialog = activity?.loadHomepageList(items, expandCallback = {
                homeViewModel.expandAndReturn(it)
            }, dismissCallback = {
                homeViewModel.popup(null)
                bottomSheetDialog = null
            }, deleteCallback = delete)
        }

        homeViewModel.reloadStored()
        homeViewModel.loadAndCancel(DataStoreHelper.currentHomePage, false)
        //loadHomePage(false)

        // nice profile pic on homepage
        //home_profile_picture_holder?.isVisible = false
        // just in case

        //TODO READD THIS
        /*for (syncApi in OAuth2Apis) {
            val login = SyncAPI2.loginInfo()
            val pic = login?.profilePicture
            if (home_profile_picture?.setImage(
                    pic,
                    errorImageDrawable = errorProfilePic
                ) == true
            ) {
                home_profile_picture_holder?.isVisible = true
                break
            }
        }*/
    }

    private fun updateTvRailFocus() {
        if (!isLayout(TV or EMULATOR)) return
        // home_api_holder is glued to the header row's top by the mirror logic in
        // the scroll listener above. Only target the provider button while the
        // holder is actually on screen; once the header scrolls off (y < 0) let
        // the rail fall back to default focus search so RIGHT enters content rows
        val holder = binding?.homeApiHolder
        val target =
            if (holder != null && holder.isVisible && holder.y >= 0f) R.id.home_change_api
            else View.NO_ID
        val rail = activity?.findViewById<View>(R.id.nav_rail_view) ?: return
        rail.nextFocusRightId = target
        for (focusView in arrayOf(
            R.id.navigation_downloads,
            R.id.navigation_home,
            R.id.navigation_search,
            R.id.navigation_library,
            R.id.navigation_settings,
        )) {
            rail.findViewById<View>(focusView)?.nextFocusRightId = target
        }
    }

    private fun handleTvBackPress(helper: BackPressedCallbackHelper.CallbackHelper) {
        // Only apply custom behavior on TV interface
        if (!isLayout(TV)) {
            helper.runDefault()
            return
        }
        val currentFocus = activity?.currentFocus ?: run {
            helper.runDefault()
            return
        }
        // isInsideRecycle is true when focus is inside home_master_recycler
        var parent = currentFocus.parent
        var isInsideRecycler = false
        while (parent != null) {
            if (parent is View && parent.id == R.id.home_master_recycler) {
                isInsideRecycler = true
                break
            }
            parent = parent.parent
        }
        when {
            // Case 1: Focus is within plugin content -> Move to plugin selector
            isInsideRecycler -> {
                binding?.homeMasterRecycler?.scrollToPosition(0)
                // Defer focus request until after scroll ends
                binding?.homeChangeApi?.post {
                    binding?.homeChangeApi?.requestFocus()
                }
            }
            // Case 2: Focus is on plugin selector or nearby buttons -> Move to home navigation
            currentFocus.id == R.id.home_change_api ||
            currentFocus.id == R.id.home_preview_reload_provider ||
            currentFocus.id == R.id.home_preview_search_button -> {
                activity?.findViewById<View>(R.id.navigation_home)?.requestFocus()
            }
            // Case 3: Any other location -> Use default back behavior
            else -> helper.runDefault()
        }
    }
}
