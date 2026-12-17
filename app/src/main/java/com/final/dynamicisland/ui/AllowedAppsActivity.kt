package com.final.dynamicisland.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.final.dynamicisland.R
import com.final.dynamicisland.data.IslandPrefs
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.concurrent.Executors

class AllowedAppsActivity : AppCompatActivity() {

    private lateinit var prefs: IslandPrefs
    private lateinit var adapter: AllowedAppsAdapter
    private lateinit var progressApps: ProgressBar
    private lateinit var tvAppCount: TextView
    private lateinit var etSearchApps: EditText

    private val executor = Executors.newSingleThreadExecutor()
    private val allApps = mutableListOf<AllowedAppItem>()
    private var currentQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_allowed_apps)

        prefs = IslandPrefs(this)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbarAllowedApps)
        toolbar.setNavigationOnClickListener { finish() }

        progressApps = findViewById(R.id.progressApps)
        tvAppCount = findViewById(R.id.tvAppCount)
        etSearchApps = findViewById(R.id.etSearchApps)

        adapter = AllowedAppsAdapter(packageManager) { pkg, allowed ->
            prefs.setAppAllowed(pkg, allowed)
            updateCountLabel()
        }

        val recyclerView = findViewById<RecyclerView>(R.id.rvAllowedApps)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        etSearchApps.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString()?.trim().orEmpty()
                applyFilter()
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })

        findViewById<MaterialButton>(R.id.btnEnableAll).setOnClickListener {
            val allPkgs = allApps.map { it.packageName }
            prefs.setAllAppsAllowed(allPkgs, true)
            allApps.forEach { it.isAllowed = true }
            applyFilter()
            updateCountLabel()
        }

        findViewById<MaterialButton>(R.id.btnDisableAll).setOnClickListener {
            val allPkgs = allApps.map { it.packageName }
            prefs.setAllAppsAllowed(allPkgs, false)
            allApps.forEach { it.isAllowed = false }
            applyFilter()
            updateCountLabel()
        }

        loadInstalledApps()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun loadInstalledApps() {
        progressApps.visibility = View.VISIBLE
        executor.execute {
            val disabled = prefs.getDisabledPackages()
            val pm = packageManager
            val installed = pm.getInstalledApplications(0)
                .asSequence()
                .filter { it.packageName != packageName }
                .map { appInfo ->
                    val label = try {
                        pm.getApplicationLabel(appInfo).toString().trim()
                    } catch (_: Exception) {
                        appInfo.packageName
                    }.ifEmpty { appInfo.packageName }

                    AllowedAppItem(
                        appName = label,
                        packageName = appInfo.packageName,
                        isAllowed = !disabled.contains(appInfo.packageName)
                    )
                }
                .sortedBy { it.appName.lowercase(Locale.getDefault()) }
                .toList()

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps.clear()
                allApps.addAll(installed)
                progressApps.visibility = View.GONE
                applyFilter()
                updateCountLabel()
            }
        }
    }

    private fun applyFilter() {
        val query = currentQuery.lowercase(Locale.getDefault())
        val filtered = if (query.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.appName.lowercase(Locale.getDefault()).contains(query) ||
                    it.packageName.lowercase(Locale.getDefault()).contains(query)
            }
        }
        adapter.submitList(filtered)
    }

    private fun updateCountLabel() {
        val enabledCount = allApps.count { it.isAllowed }
        tvAppCount.text = "$enabledCount / ${allApps.size} apps enabled"
    }
}
