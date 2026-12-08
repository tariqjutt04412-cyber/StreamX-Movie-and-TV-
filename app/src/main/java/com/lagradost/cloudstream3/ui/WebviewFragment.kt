package com.lagradost.cloudstream3.ui

import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.fragment.app.FragmentActivity
import androidx.navigation.fragment.findNavController
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.databinding.FragmentWebviewBinding
import com.lagradost.cloudstream3.network.WebViewResolver
import com.lagradost.cloudstream3.utils.AppContextUtils.loadRepository

class WebviewFragment : BaseFragment<FragmentWebviewBinding>(
    BaseFragment.BindingCreator.Inflate(FragmentWebviewBinding::inflate)
) {

    override fun fixLayout(view: View) = Unit

    override fun onBindingCreated(binding: FragmentWebviewBinding) {
        val url = arguments?.getString(WEBVIEW_URL) ?: "".also {
            findNavController().popBackStack()
        }

        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
            val targetUrl = request?.url?.toString()
            if (StreamXAdShield.isBlockedExternalScheme(targetUrl)) {
                return true
            }
                val requestUrl = request?.url.toString()
                val performedAction = MainActivity.handleAppIntentUrl(activity, requestUrl, true)
                if (performedAction) {
                    findNavController().popBackStack()
                    return true
                }

                return super.shouldOverrideUrlLoading(view, request)
            }
        }

        binding.webView.apply {
            WebViewResolver.webViewUserAgent = settings.userAgentString

            addJavascriptInterface(RepoApi(activity), "RepoApi")
            settings.javaScriptEnabled = true
            settings.userAgentString = USER_AGENT
            settings.domStorageEnabled = true

            loadUrl(url)
        }
    }

    companion object {
        private const val WEBVIEW_URL = "webview_url"
        fun newInstance(webViewUrl: String) =
            Bundle().apply {
                putString(WEBVIEW_URL, webViewUrl)
            }
    }

    private class RepoApi(val activity: FragmentActivity?) {
        @JavascriptInterface
        fun installRepo(repoUrl: String) {
            activity?.loadRepository(repoUrl)
        }
    }
}


internal object StreamXAdShield {
    private val blockedHosts = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "googletagmanager.com",
        "googletagservices.com",
        "adnxs.com",
        "pubmatic.com",
        "rubiconproject.com",
        "criteo.com",
        "taboola.com",
        "outbrain.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.com",
        "adcolony.com",
        "vungle.com",
        "unityads.unity3d.com",
        "appsflyer.com",
        "adjust.com",
        "branch.io",
        "scorecardresearch.com"
    )

    fun isBlockedHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = try {
            android.net.Uri.parse(url).host?.lowercase() ?: ""
        } catch (_: Throwable) {
            ""
        }
        if (host.isEmpty()) return false
        return blockedHosts.any { domain -> host == domain || host.endsWith(".$domain") }
    }

    fun emptyBlockedResponse(): android.webkit.WebResourceResponse {
        return android.webkit.WebResourceResponse(
            "text/plain",
            "utf-8",
            java.io.ByteArrayInputStream(ByteArray(0))
        )
    }

    fun isBlockedExternalScheme(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        return lower.startsWith("intent://") || lower.startsWith("market://")
    }

    fun applyWebViewHardening(webView: android.webkit.WebView) {
        try {
            webView.settings.apply {
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
            }
        } catch (_: Throwable) {}
    }
}
