package com.webguard.parental.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.webguard.parental.R

/**
 * Temporary public entry point while the official store release is being prepared.
 * The existing PIN and dashboard flow remains in place for the store build.
 */
class WipActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RevertHelper.revertAll(this)
        setContentView(R.layout.activity_wip)
    }
}
