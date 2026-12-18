package com.webguard.parental.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.webguard.parental.WebGuardApp
import com.webguard.parental.data.ActivityLogStore
import com.webguard.parental.databinding.ActivityPinBinding

class PinActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPinBinding
    private val prefs by lazy { WebGuardApp.instance.prefs }

    private var mode: String = MODE_UNLOCK
    private var step: Int = STEP_VERIFY_OR_ENTER
    private var firstNewPin: String = ""
    private val entered = StringBuilder()

    private val handler = Handler(Looper.getMainLooper())
    private val lockoutTicker = object : Runnable {
        override fun run() {
            val rem = prefs.getLockoutRemainingMs()
            if (rem > 0L) {
                val secs = ((rem + 999) / 1000).toInt()
                binding.tvPinError.text = "Too many attempts. Try again in ${secs}s"
                setKeypadEnabled(false)
                handler.postDelayed(this, 500L)
            } else {
                binding.tvPinError.text = ""
                setKeypadEnabled(true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        binding = ActivityPinBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.ivPinMascot.setImageResource(AppIconManager.getPreviewDrawableRes())

        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_UNLOCK
        if (!prefs.hasPin()) {
            mode = MODE_SETUP
            step = STEP_CREATE_FIRST
        } else if (mode == MODE_CHANGE_PIN) {
            step = STEP_VERIFY_OLD_FOR_CHANGE
        } else {
            step = STEP_VERIFY_OR_ENTER
        }

        // If already unlocked in normal mode, go straight to MainActivity
        if (mode == MODE_UNLOCK && WebGuardApp.instance.isParentSessionUnlocked) {
            openMainAndFinish()
            return
        }

        setupKeypad()
        updateHeaderUi()
        updateDots()
    }

    override fun onResume() {
        super.onResume()
        if (prefs.getLockoutRemainingMs() > 0L && mode != MODE_SETUP) {
            handler.post(lockoutTicker)
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(lockoutTicker)
    }

    private fun setupKeypad() {
        val digitButtons = listOf(
            binding.btnKey0 to '0',
            binding.btnKey1 to '1',
            binding.btnKey2 to '2',
            binding.btnKey3 to '3',
            binding.btnKey4 to '4',
            binding.btnKey5 to '5',
            binding.btnKey6 to '6',
            binding.btnKey7 to '7',
            binding.btnKey8 to '8',
            binding.btnKey9 to '9'
        )
        for ((btn, digit) in digitButtons) {
            btn.setOnClickListener {
                if (entered.length < MAX_PIN_LENGTH) {
                    entered.append(digit)
                    binding.tvPinError.text = ""
                    updateDots()
                }
            }
        }

        binding.btnKeyDel.setOnClickListener {
            if (entered.isNotEmpty()) {
                entered.deleteCharAt(entered.length - 1)
                updateDots()
            }
        }

        binding.btnKeyOk.setOnClickListener {
            submitPin()
        }

        if (mode == MODE_ADMIN_PAUSE || mode == MODE_CHANGE_PIN) {
            binding.btnPinCancel.visibility = View.VISIBLE
            binding.btnPinCancel.setOnClickListener { finish() }
        }
    }

    private fun setKeypadEnabled(enabled: Boolean) {
        val views = listOf(
            binding.btnKey0, binding.btnKey1, binding.btnKey2, binding.btnKey3,
            binding.btnKey4, binding.btnKey5, binding.btnKey6, binding.btnKey7,
            binding.btnKey8, binding.btnKey9, binding.btnKeyDel, binding.btnKeyOk
        )
        views.forEach { it.isEnabled = enabled }
    }

    private fun updateHeaderUi() {
        val customPrompt = intent.getStringExtra(EXTRA_PROMPT_MESSAGE)
        when {
            mode == MODE_SETUP && step == STEP_CREATE_FIRST -> {
                binding.tvPinTitle.text = "Create Parent PIN"
                binding.tvPinSubtitle.text = "Choose a 4 to 8 digit PIN only the parent knows"
            }
            mode == MODE_SETUP && step == STEP_CREATE_CONFIRM -> {
                binding.tvPinTitle.text = "Confirm Parent PIN"
                binding.tvPinSubtitle.text = "Re-enter your new PIN to confirm"
            }
            mode == MODE_CHANGE_PIN && step == STEP_VERIFY_OLD_FOR_CHANGE -> {
                binding.tvPinTitle.text = "Current Parent PIN"
                binding.tvPinSubtitle.text = "Enter your current PIN first"
            }
            mode == MODE_CHANGE_PIN && step == STEP_CREATE_FIRST -> {
                binding.tvPinTitle.text = "New Parent PIN"
                binding.tvPinSubtitle.text = "Enter a new 4 to 8 digit PIN"
            }
            mode == MODE_CHANGE_PIN && step == STEP_CREATE_CONFIRM -> {
                binding.tvPinTitle.text = "Confirm New PIN"
                binding.tvPinSubtitle.text = "Re-enter your new PIN to save"
            }
            mode == MODE_ADMIN_PAUSE -> {
                binding.tvPinTitle.text = "Protected Setting"
                binding.tvPinSubtitle.text = customPrompt
                    ?: "Enter Parent PIN to pause protection for 5 minutes"
            }
            else -> {
                binding.tvPinTitle.text = "WebGuard Parent PIN"
                binding.tvPinSubtitle.text = "Enter your PIN to open parental controls"
            }
        }
    }

    private fun updateDots() {
        val count = entered.length
        val minSlots = maxOf(4, count)
        val sb = StringBuilder()
        for (i in 0 until minSlots) {
            if (i > 0) sb.append(' ')
            sb.append(if (i < count) '●' else '○')
        }
        binding.tvPinDots.text = sb.toString()
    }

    private fun submitPin() {
        val pin = entered.toString()
        if (pin.length < MIN_PIN_LENGTH) {
            binding.tvPinError.text = "PIN must be at least $MIN_PIN_LENGTH digits"
            return
        }

        when {
            step == STEP_CREATE_FIRST -> {
                firstNewPin = pin
                entered.clear()
                step = STEP_CREATE_CONFIRM
                updateHeaderUi()
                updateDots()
            }

            step == STEP_CREATE_CONFIRM -> {
                if (pin == firstNewPin) {
                    prefs.setPin(pin)
                    Toast.makeText(this, "Parent PIN saved", Toast.LENGTH_SHORT).show()
                    if (mode == MODE_CHANGE_PIN) {
                        finish()
                    } else {
                        WebGuardApp.instance.isParentSessionUnlocked = true
                        openMainAndFinish()
                    }
                } else {
                    entered.clear()
                    firstNewPin = ""
                    step = STEP_CREATE_FIRST
                    binding.tvPinError.text = "PINs did not match. Try again."
                    updateHeaderUi()
                    updateDots()
                }
            }

            step == STEP_VERIFY_OLD_FOR_CHANGE -> {
                if (prefs.getLockoutRemainingMs() > 0L) {
                    handler.post(lockoutTicker)
                    return
                }
                if (prefs.verifyPin(pin)) {
                    entered.clear()
                    step = STEP_CREATE_FIRST
                    binding.tvPinError.text = ""
                    updateHeaderUi()
                    updateDots()
                } else {
                    handleWrongPin()
                }
            }

            else -> {
                if (prefs.getLockoutRemainingMs() > 0L) {
                    handler.post(lockoutTicker)
                    return
                }
                if (prefs.verifyPin(pin)) {
                    if (mode == MODE_ADMIN_PAUSE) {
                        prefs.setAdminPauseMinutes(5)
                        Toast.makeText(
                            this,
                            "Parent admin pause active for 5 minutes",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                    } else {
                        WebGuardApp.instance.isParentSessionUnlocked = true
                        openMainAndFinish()
                    }
                } else {
                    handleWrongPin()
                }
            }
        }
    }

    private fun handleWrongPin() {
        val attempts = prefs.getFailedAttempts()
        val lockedOut = prefs.getLockoutRemainingMs() > 0L
        val contextLabel = when (mode) {
            MODE_ADMIN_PAUSE -> "Protected Setting PIN Prompt"
            MODE_CHANGE_PIN -> "Change PIN Verification"
            else -> "WebGuard Parent Login"
        }
        val reason = if (lockedOut) {
            "Wrong PIN entered (attempt #$attempts — temporary lockout triggered)"
        } else {
            "Wrong PIN entered (attempt #$attempts)"
        }
        ActivityLogStore.record(this, "AUTH_FAIL", contextLabel, reason)

        entered.clear()
        updateDots()
        if (lockedOut) {
            handler.post(lockoutTicker)
        } else {
            val remaining = (5 - attempts).coerceAtLeast(1)
            binding.tvPinError.text = "Incorrect PIN ($remaining tries before cooldown)"
        }
    }

    private fun openMainAndFinish() {
        val needsWizard = !prefs.setupWizardCompleted &&
            (!com.webguard.parental.vpn.WebGuardVpnService.isRunning ||
                !com.webguard.parental.accessibility.BrowserGuardAccessibilityService.isServiceConnected)
        val target = if (needsWizard) SetupWizardActivity::class.java else MainActivity::class.java
        val intent = Intent(this, target).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(intent)
        finish()
    }

    companion object {
        const val EXTRA_MODE = "pin_mode"
        const val EXTRA_PROMPT_MESSAGE = "pin_prompt_msg"

        const val MODE_UNLOCK = "unlock"
        const val MODE_SETUP = "setup"
        const val MODE_CHANGE_PIN = "change_pin"
        const val MODE_ADMIN_PAUSE = "admin_pause"

        private const val STEP_VERIFY_OR_ENTER = 0
        private const val STEP_CREATE_FIRST = 1
        private const val STEP_CREATE_CONFIRM = 2
        private const val STEP_VERIFY_OLD_FOR_CHANGE = 3

        private const val MIN_PIN_LENGTH = 4
        private const val MAX_PIN_LENGTH = 8
    }
}
