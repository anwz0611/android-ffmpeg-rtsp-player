package com.jxj.ffmpegrtspplayer

import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.widget.Button
import android.widget.Toast


class MainActivity : BaseInsetsActivity() {

    private lateinit var btnSinglePlayer: Button
    private lateinit var btnAiDemo: Button
    private lateinit var btnMultiPlayer: Button
    private lateinit var btnYuvTest: Button
    private lateinit var btnTransformTest: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyEdgeToEdge(findViewById(android.R.id.content), top = true, bottom = true)

        initViews()
        setupClickListeners()
    }

    private fun initViews() {
        btnSinglePlayer = findViewById(R.id.btn_single_player)
        btnAiDemo = findViewById(R.id.btn_ai_demo)
        btnMultiPlayer = findViewById(R.id.btn_multi_player)
        btnYuvTest = findViewById(R.id.btn_yuv_test)
        btnTransformTest = findViewById(R.id.btn_transform_test)
    }

    private fun setupClickListeners() {
        findViewById<Button>(R.id.btn_vulkan_player).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 26) {
                startActivity(Intent(this, SinglePlayerActivity::class.java).putExtra("vulkan", true))
            } else {
                Toast.makeText(this, "Vulkan 需要 Android 8.0 或更高版本", Toast.LENGTH_LONG).show()
            }
        }
        findViewById<Button>(R.id.btn_vulkan_ai).setOnClickListener {
            startActivity(Intent(this, VulkanAiActivity::class.java))
        }
        btnSinglePlayer.setOnClickListener {
            startActivity(Intent(this, SinglePlayerActivity::class.java))
        }

        btnAiDemo.setOnClickListener {
            startActivity(Intent(this, AiDemoActivity::class.java))
        }

        btnMultiPlayer.setOnClickListener {
            startActivity(Intent(this, MultiPlayerActivity::class.java))
        }

        btnYuvTest.setOnClickListener {
            startActivity(Intent(this, YUVTestActivity::class.java))
        }


        btnTransformTest.setOnClickListener {
            startActivity(Intent(this, TransformTestActivity::class.java))
        }
    }
}
