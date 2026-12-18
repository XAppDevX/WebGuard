package com.webguard.parental.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.webguard.parental.databinding.ActivityBlockedOverlayBinding

class BlockedOverlayActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBlockedOverlayBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBlockedOverlayBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyIntentExtras(intent)

        binding.btnGoHome.setOnClickListener {
            goHome()
        }

        binding.btnParentAccess.setOnClickListener {
            val pinIntent = Intent(this, PinActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_UNLOCK)
            }
            startActivity(pinIntent)
            finish()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goHome()
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE)
        val detail = intent.getStringExtra(EXTRA_DETAIL)
        if (!title.isNullOrBlank()) binding.tvBlockedTitle.text = title
        if (!detail.isNullOrBlank()) binding.tvBlockedDetail.text = detail
    }

    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }

    companion object {
        const val EXTRA_TITLE = "blocked_title"
        const val EXTRA_DETAIL = "blocked_detail"
    }
}
