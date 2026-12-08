package com.grabdl.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONTokener

class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var urlBox: EditText
    private lateinit var dm: DownloadManager

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val fileRegex = Regex(
        """\.(zip|rar|7z|tar|gz|apk|exe|msi|iso|dmg|pdf|epub|docx?|xlsx?|pptx?|mp3|m4a|flac|wav|ogg|mp4|mkv|avi|mov|webm|jpe?g|png|gif|webp|torrent|srt)$""",
        RegexOption.IGNORE_CASE
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

        urlBox = EditText(this).apply {
            hint = "Search or type URL"
            maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ -> load(text.toString()); true }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(urlBox, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(btn("Go") { load(urlBox.text.toString()) })
        }

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    urlBox.setText(url)
                }
            }
            setDownloadListener { url, _, cd, mime, _ ->
                enqueue(url, URLUtil.guessFileName(url, cd, mime))
                toast("Download started")
            }
        }

        val grabBtn = btn("Grab links") { grab(false) }
        grabBtn.setOnLongClickListener { grab(true); true }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf(
                btn("Back") { if (web.canGoBack()) web.goBack() },
                btn("Reload") { web.reload() },
                grabBtn,
                btn("Files") { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
            ).forEach { addView(it, LinearLayout.LayoutParams(0, WRAP, 1f)) }
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(web, LinearLayout.LayoutParams(MATCH, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        })

        load(intent?.dataString ?: "https://www.google.com")
    }

    private fun btn(label: String, onClick: () -> Unit) =
        Button(this).apply { text = label; setOnClickListener { onClick() } }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun load(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            !t.contains(" ") && t.contains(".") -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        web.loadUrl(url)
    }

    // Collects links from the current page. Short tap = file links only, long-press = every link.
    private fun grab(showAll: Boolean) {
        val js = "(function(){var s=new Set();" +
            "document.querySelectorAll('a[href],video[src],audio[src],source[src]').forEach(function(e){" +
            "var u=e.href||e.src;if(u&&/^https?:/i.test(u))s.add(u)});" +
            "return JSON.stringify(Array.from(s));})()"
        web.evaluateJavascript(js) { raw ->
            val list: List<String> = try {
                val arr = JSONArray(JSONTokener(raw).nextValue() as String)
                List(arr.length()) { arr.getString(it) }
            } catch (e: Exception) {
                emptyList()
            }
            val links = if (showAll) list
            else list.filter { fileRegex.containsMatchIn(Uri.parse(it).path ?: "") }
            if (links.isEmpty()) {
                toast("No file links found. Long-press Grab to list all links.")
            } else {
                showPicker(links)
            }
        }
    }

    private fun showPicker(links: List<String>) {
        val names = links.map { URLUtil.guessFileName(it, null, null) }
        val checked = BooleanArray(links.size) { true }
        val d = AlertDialog.Builder(this)
            .setTitle("${links.size} links")
            .setMultiChoiceItems(names.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Download") { _, _ ->
                var n = 0
                links.forEachIndexed { i, u -> if (checked[i]) { enqueue(u, names[i]); n++ } }
                toast("$n downloads started")
            }
            .setNeutralButton("All / None", null)
            .setNegativeButton("Cancel", null)
            .create()
        d.show()
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val setTo = !checked.all { it }
            for (i in checked.indices) {
                checked[i] = setTo
                d.listView.setItemChecked(i, setTo)
            }
        }
    }

    private fun enqueue(url: String, filename: String) {
        try {
            val req = DownloadManager.Request(Uri.parse(url))
            CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
            req.addRequestHeader("User-Agent", web.settings.userAgentString)
            req.addRequestHeader("Referer", web.url ?: url)
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            dm.enqueue(req)
        } catch (e: Exception) {
            toast("Failed: ${e.message}")
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
