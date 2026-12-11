package com.obot.testapp

import android.os.Bundle
import android.view.WindowManager
import com.obot.testapp.databinding.ActivityTestSecureBinding

/** 禁止截图的安全页：窗口置 FLAG_SECURE，供截图护栏补验（t0169）。 */
class TestSecureActivity : TestBaseActivity() {
    private lateinit var binding: ActivityTestSecureBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        binding = ActivityTestSecureBinding.inflate(layoutInflater)
        setContentView(binding.root)
    }
}
