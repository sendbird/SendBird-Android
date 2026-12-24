package com.sendbird.android.sample.main

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.snackbar.Snackbar
import com.sendbird.android.sample.databinding.ActivityLoginBinding
import com.sendbird.android.sample.utils.collectWhileStarted
import com.sendbird.android.sample.utils.setUpEdgeToEdge
import com.sendbird.android.sample.utils.showToast
import com.sendbird.android.sample.widget.WaitingDialog

class LoginActivity : AppCompatActivity() {

    private val viewModel: LoginViewModel by viewModels()
    private val waitingDialog = WaitingDialog(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()

        binding.edittextLoginUserId.setText(viewModel.savedUserId)
        binding.edittextLoginUserNickname.setText(viewModel.savedNickname)
        binding.edittextLoginUserId.setSelectAllOnFocus(true)
        binding.edittextLoginUserNickname.setSelectAllOnFocus(true)

        binding.buttonLoginConnect.setOnClickListener {
            viewModel.connect(
                binding.edittextLoginUserId.text.toString(),
                binding.edittextLoginAccessToken.text.toString(),
                binding.edittextLoginUserNickname.text.toString(),
            )
        }

        binding.textLoginVersions.text = BaseApplication.getVersionText(this)

        collectWhileStarted(viewModel.isConnecting, waitingDialog::setShowing)
        collectWhileStarted(viewModel.events) { event ->
            when (event) {
                is LoginEvent.ShowError -> {
                    showToast(event.toast)
                    Snackbar.make(binding.layoutLogin, event.snackbar, Snackbar.LENGTH_SHORT).show()
                }
                LoginEvent.LoggedIn -> {
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                }
            }
        }
    }
}
