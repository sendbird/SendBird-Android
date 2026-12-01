package com.sendbird.android.sample.openchannel

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doOnTextChanged
import com.sendbird.android.sample.databinding.ActivityCreateOpenChannelBinding
import com.sendbird.android.sample.utils.collectWhileStarted
import com.sendbird.android.sample.utils.hideKeyboard
import com.sendbird.android.sample.utils.setUpActionBar
import com.sendbird.android.sample.utils.setUpEdgeToEdge
import com.sendbird.android.sample.utils.showToast

/**
 * Allows a user to create an Open Channel.
 *
 * #################### SECURITY TIPS ####################
 * Before launching, review "Allow creating open channels" in Sendbird Dashboard > Settings > Application >
 * Security > Access control list. It is on by default so that samples run without setup.
 * Most apps should turn it off, because while it is on, any user can create open channels.
 * #################### SECURITY TIPS ####################
 */
class CreateOpenChannelActivity : AppCompatActivity() {

    private val viewModel: CreateOpenChannelViewModel by viewModels()

    private lateinit var binding: ActivityCreateOpenChannelBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCreateOpenChannelBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarCreateOpenChannel)

        binding.buttonCreateOpenChannel.setOnClickListener {
            viewModel.createOpenChannel(binding.edittextCreateOpenChannelName.text.toString())
        }
        binding.edittextCreateOpenChannelName.doOnTextChanged { _, _, _, _ -> updateCreateButton() }
        collectWhileStarted(viewModel.isCreating) { updateCreateButton() }

        collectWhileStarted(viewModel.events) { event ->
            when (event) {
                is CreateOpenChannelEvent.ShowError -> showToast(event.text)
                CreateOpenChannelEvent.Created -> {
                    setResult(RESULT_OK)
                    finish()
                }
            }
        }
    }

    private fun updateCreateButton() {
        binding.buttonCreateOpenChannel.isEnabled =
            !binding.edittextCreateOpenChannelName.text.isNullOrEmpty() && !viewModel.isCreating.value
    }

    override fun onPause() {
        super.onPause()
        hideKeyboard(binding.edittextCreateOpenChannelName)
    }
}
