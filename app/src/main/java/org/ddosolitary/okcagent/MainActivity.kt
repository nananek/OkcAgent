package org.ddosolitary.okcagent

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.*
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import org.ddosolitary.okcagent.gpg.GpgApi
import org.ddosolitary.okcagent.ssh.SshAgentPolicy
import org.ddosolitary.okcagent.ssh.SshApi
import org.ddosolitary.okcagent.ssh.SshAuthKeys
import org.ddosolitary.okcagent.ssh.SshKeyExpansion
import org.ddosolitary.okcagent.ssh.SshKeyInfo
import org.ddosolitary.okcagent.ssh.SshSettings
import org.openintents.openpgp.OpenPgpError
import org.openintents.openpgp.util.OpenPgpApi
import org.openintents.openpgp.util.OpenPgpApi.ACTION_GET_SIGN_KEY_ID
import org.openintents.openpgp.util.OpenPgpApi.EXTRA_SIGN_KEY_ID
import org.openintents.openpgp.util.OpenPgpApi.RESULT_CODE
import org.openintents.openpgp.util.OpenPgpApi.RESULT_ERROR
import org.openintents.openpgp.util.OpenPgpApi.RESULT_INTENT
import org.openintents.ssh.authentication.SshAuthenticationApi
import org.openintents.ssh.authentication.request.KeySelectionRequest
import org.openintents.ssh.authentication.response.KeySelectionResponse
import java.util.*


class MainActivity : AppCompatActivity() {
	private class SshKeyViewHolder(val view: View) : RecyclerView.ViewHolder(view)

	private class SshKeyListAdaptor(
		private val touchHelper: ItemTouchHelper,
		var keys: MutableList<SshKeyInfo>,
		private val onEditNickname: (SshKeyInfo) -> Unit,
	) : RecyclerView.Adapter<SshKeyViewHolder>() {

		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SshKeyViewHolder {
			val view = LayoutInflater.from(parent.context).inflate(R.layout.view_ssh_key, parent, false)
			return SshKeyViewHolder(view)
		}

		override fun getItemCount(): Int {
			return if (keys.size == 0) 1 else keys.size
		}

		@SuppressLint("ClickableViewAccessibility")
		override fun onBindViewHolder(holder: SshKeyViewHolder, position: Int) {
			val textView = holder.view.findViewById<TextView>(R.id.text_ssh_key)
			val button = holder.view.findViewById<ImageButton>(R.id.button_remove)
			if (keys.size == 0) {
				textView.text = holder.view.context.getString(R.string.text_no_ssh_key)
				textView.contentDescription = null
				textView.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
				textView.isClickable = false
				textView.isFocusable = false
				textView.setOnClickListener(null)
				button.visibility = View.GONE
				button.setOnClickListener(null)
			} else {
				val key = keys[position]
				val serial = key.tokenSerial.trim()
				val nickname = SshAgentPolicy.normalizeNickname(key.nickname)
				val displayText = buildString {
					if (nickname.isNotEmpty()) {
						append(nickname)
						append('\n')
					}
					append(key.description)
					if (serial.isNotEmpty()) {
						append('\n')
						append(holder.view.context.getString(R.string.text_yubikey_serial, serial))
					}
				}
				textView.text = displayText
				textView.contentDescription = holder.view.context.getString(
					R.string.text_edit_ssh_key_nickname,
					displayText
				)
				textView.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_edit, 0)
				textView.isClickable = true
				textView.isFocusable = true
				textView.setOnClickListener { onEditNickname(key) }
				button.visibility = View.VISIBLE
				button.setOnClickListener {
					keys.removeAt(holder.bindingAdapterPosition)
					SshKeyInfo.save(keys, it.context)
					if (keys.size == 0) {
						notifyItemChanged(0)
					} else {
						notifyItemRemoved(holder.bindingAdapterPosition)
					}
				}
			}
			holder.view.findViewById<ImageView>(R.id.img_drag_handle).setOnTouchListener { _, event ->
				if (event.actionMasked == MotionEvent.ACTION_DOWN) {
					touchHelper.startDrag(holder)
				}
				false
			}
		}
	}

	private val pref by lazy {
		getSharedPreferences(getString(R.string.pref_main), Context.MODE_PRIVATE)
	}
	private var sshApi: SshApi? = null
	private var gpgApi: GpgApi? = null
	private lateinit var adaptor: SshKeyListAdaptor

	private val selectSshKeyLauncher = registerForActivityResult(
		ActivityResultContracts.StartIntentSenderForResult()
	) { result -> onApiResult(result) { data -> sshApi?.executeApi(data)?.let(::addSshKeyCallback) } }

	private val selectGpgKeyLauncher = registerForActivityResult(
		ActivityResultContracts.StartIntentSenderForResult()
	) { result -> onApiResult(result) { data -> gpgApi?.executeApi(data, null, null)?.let(::selectGpgKeyCallback) } }

	private val termuxPermissionLauncher = registerForActivityResult(
		ActivityResultContracts.RequestPermission()
	) { granted ->
		if (granted) runTermuxSetup() else showError(this, R.string.error_termux_permission)
	}

	private val notificationPermissionLauncher = registerForActivityResult(
		ActivityResultContracts.RequestPermission()
	) { updateWarnings() }

	private fun onApiResult(result: ActivityResult, handler: (Intent) -> Unit) {
		val data = result.data
		if (result.resultCode == RESULT_OK && data != null) handler(data)
	}

	private fun addSshKeyCallback(intent: Intent) {
		val res = KeySelectionResponse(intent)
		when (res.resultCode) {
			SshAuthenticationApi.RESULT_CODE_SUCCESS -> {
				val keyId = res.keyId ?: return showError(this@MainActivity, R.string.error_api)
				val selected = SshKeyInfo(keyId, res.keyDescription ?: keyId)
				val api = sshApi
				val authKeys = if (api != null) {
					SshAuthKeys.fetch({ api.executeApi(it) }, selected.id)
				} else null
				addSshKeys(SshKeyExpansion.resolveAddedKeys(selected, authKeys))
			}
			SshAuthenticationApi.RESULT_CODE_ERROR -> showError(
				this@MainActivity,
				res.error?.message ?: getString(R.string.error_api)
			)
			SshAuthenticationApi.RESULT_CODE_USER_INTERACTION_REQUIRED -> selectSshKeyLauncher.launch(
				IntentSenderRequest.Builder(res.pendingIntent.intentSender).build()
			)
		}
	}

	private fun selectGpgKeyCallback(intent: Intent) {
		when (intent.getIntExtra(RESULT_CODE, -1)) {
			OpenPgpApi.RESULT_CODE_SUCCESS -> updateGpgKeyId(intent.getLongExtra(EXTRA_SIGN_KEY_ID, -1))
			OpenPgpApi.RESULT_CODE_ERROR -> showError(
				this@MainActivity,
				IntentCompat.getParcelableExtra(intent, RESULT_ERROR, OpenPgpError::class.java)?.message
					?: getString(R.string.error_api)
			)
			OpenPgpApi.RESULT_CODE_USER_INTERACTION_REQUIRED -> {
				val pi = IntentCompat.getParcelableExtra(intent, RESULT_INTENT, PendingIntent::class.java)
					?: return showError(this, R.string.error_api)
				selectGpgKeyLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
			}
		}
	}

	private fun addSshKeys(newKeys: List<SshKeyInfo>) {
		val before = adaptor.keys.size
		var added = 0
		for (key in newKeys) {
			if (adaptor.keys.any { it.id == key.id }) continue
			adaptor.keys.add(key)
			added++
		}
		if (added == 0) {
			showError(this, R.string.error_duplicate_ssh_key)
			return
		}
		SshKeyInfo.save(adaptor.keys, this)
		if (before == 0) {
			adaptor.notifyDataSetChanged()
		} else {
			adaptor.notifyItemRangeInserted(before, added)
		}
	}

	private fun migrateSshKeys(api: SshApi) {
		val current = adaptor.keys.toList()
		val migrated = SshKeyExpansion.expand(current) { id ->
			SshAuthKeys.fetch({ api.executeApi(it) }, id)
		}
		if (migrated == current) return
		adaptor.keys.clear()
		adaptor.keys.addAll(migrated)
		SshKeyInfo.save(adaptor.keys, this)
		adaptor.notifyDataSetChanged()
	}

	private fun updateGpgKeyId(keyId: Long) {
		val prefEditor = pref.edit()
		val gpgText = findViewById<TextView>(R.id.text_gpg_key)
		if (keyId == 0L) {
			prefEditor.remove(getString(R.string.key_gpg_key))
			gpgText.text = getString(R.string.text_no_gpg_key)
		} else {
			prefEditor.putLong(getString(R.string.key_gpg_key), keyId)
			gpgText.text = getString(R.string.text_has_gpg_key).format(keyId)
		}
		prefEditor.apply()
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		enableEdgeToEdge()
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_main)
		applySystemBarInsets(findViewById(R.id.app_bar), findViewById(R.id.layout_content))
		setSupportActionBar(findViewById(R.id.toolbar))

		val touchHelper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
			override fun isItemViewSwipeEnabled(): Boolean = false
			override fun isLongPressDragEnabled(): Boolean = false
			override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
				makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)

			override fun onMove(
				recyclerView: RecyclerView,
				viewHolder: RecyclerView.ViewHolder,
				target: RecyclerView.ViewHolder
			): Boolean {
				val srcPos = viewHolder.bindingAdapterPosition
				val dstPos = target.bindingAdapterPosition
				Collections.swap(adaptor.keys, srcPos, dstPos)
				SshKeyInfo.save(adaptor.keys, this@MainActivity)
				adaptor.notifyItemMoved(srcPos, dstPos)
				return true
			}

			override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
		})
		adaptor = SshKeyListAdaptor(
			touchHelper,
			SshKeyInfo.load(this).toMutableList(),
			::showEditNicknameDialog
		)
		findViewById<RecyclerView>(R.id.recycler_ssh_keys).apply {
			layoutManager = LinearLayoutManager(this@MainActivity)
			adapter = adaptor
			touchHelper.attachToRecyclerView(this)
		}

		val textGpg = findViewById<TextView>(R.id.text_gpg_key)
		val gpgKeyId = pref.getLong(getString(R.string.key_gpg_key), -1)
		if (gpgKeyId == -1L) {
			textGpg.setText(R.string.text_no_gpg_key)
		} else {
			textGpg.text = getString(R.string.text_has_gpg_key).format(gpgKeyId)
		}

		findViewById<SwitchMaterial>(R.id.switch_ssh_lru_sort).apply {
			isChecked = SshSettings.isLruSortEnabled(this@MainActivity)
			setOnCheckedChangeListener { _, checked ->
				SshSettings.setLruSortEnabled(this@MainActivity, checked)
			}
		}

		if (savedInstanceState == null) {
			requestNotificationPermission()
		}
	}

	private fun showEditNicknameDialog(key: SshKeyInfo) {
		val input = EditText(this).apply {
			setText(SshAgentPolicy.normalizeNickname(key.nickname))
			hint = getString(R.string.hint_ssh_key_nickname)
			isSingleLine = true
		}
		val horizontal = resources.getDimensionPixelSize(R.dimen.padding)
		val vertical = resources.getDimensionPixelSize(R.dimen.margin)
		val container = FrameLayout(this).apply {
			setPadding(horizontal, vertical, horizontal, 0)
			addView(
				input,
				FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT
				)
			)
		}
		MaterialAlertDialogBuilder(this)
			.setTitle(R.string.dialog_ssh_key_nickname)
			.setView(container)
			.setPositiveButton(R.string.button_save) { _, _ ->
				val position = adaptor.keys.indexOfFirst { it.id == key.id }
				if (position < 0) return@setPositiveButton
				adaptor.keys[position] = adaptor.keys[position].copy(
					nickname = SshAgentPolicy.normalizeNickname(input.text.toString())
				)
				SshKeyInfo.save(adaptor.keys, this)
				adaptor.notifyItemChanged(position)
			}
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}

	private fun needsNotificationPermission(): Boolean =
		Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
			ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
			PackageManager.PERMISSION_GRANTED

	private fun requestNotificationPermission() {
		if (needsNotificationPermission()) {
			notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
		}
	}

	private fun isBatteryOptimized(): Boolean {
		// Background foreground-service starts are only restricted since Android 12.
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
		val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
		return !pm.isIgnoringBatteryOptimizations(packageName)
	}

	private fun updateWarnings() {
		val notificationsOff = !NotificationManagerCompat.from(this).areNotificationsEnabled()
		val batteryOptimized = isBatteryOptimized()
		findViewById<View>(R.id.layout_notifications).visibility =
			if (notificationsOff) View.VISIBLE else View.GONE
		findViewById<View>(R.id.layout_battery).visibility =
			if (batteryOptimized) View.VISIBLE else View.GONE
	}

	fun enableNotifications(@Suppress("UNUSED_PARAMETER") view: View) {
		// Once the user has permanently denied the prompt, only the settings page can re-enable it.
		if (needsNotificationPermission() &&
			shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
		) {
			notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
			return
		}
		openSettings(
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
					putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
				}
			} else {
				Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
			}
		)
	}

	@SuppressLint("BatteryLife")
	fun disableBatteryOptimization(@Suppress("UNUSED_PARAMETER") view: View) {
		openSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
			data = "package:$packageName".toUri()
		})
	}

	private fun openSettings(intent: Intent) {
		try {
			startActivity(intent)
		} catch (_: ActivityNotFoundException) {
			startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
		}
	}

	override fun onResume() {
		super.onResume()
		updateWarnings()
		var found = true
		try {
			packageManager.getPackageInfo(getString(R.string.provider_package_id), 0)
		} catch (_: Exception) {
			found = false
		}
		if (found) {
			if (sshApi == null) {
				val api = SshApi(this) { connected ->
					if (!connected) {
						close()
						showError(this@MainActivity, R.string.error_connect)
					} else {
						this@MainActivity.migrateSshKeys(this)
					}
				}
				sshApi = api
				api.connect()
			}
			if (gpgApi == null) {
				gpgApi = GpgApi(this) {
					if (!it) {
						close()
						showError(this@MainActivity, R.string.error_connect)
					}
				}.also { it.connect() }
			}
		}
		findViewById<Button>(R.id.button_ssh_key).isEnabled = found
		findViewById<Button>(R.id.button_termux_setup).isEnabled = TermuxSetup.isInstalled(this)
		findViewById<Button>(R.id.button_gpg_key).isEnabled = found
		findViewById<View>(R.id.layout_no_provider).visibility =
			if (found) View.GONE else View.VISIBLE
	}

	override fun onDestroy() {
		sshApi?.close()
		gpgApi?.close()
		super.onDestroy()
	}

	fun addSshKey(@Suppress("UNUSED_PARAMETER") view: View) {
		addSshKeyCallback(sshApi?.executeApi(KeySelectionRequest().toIntent()) ?: return)
	}

	fun selectGpgKey(@Suppress("UNUSED_PARAMETER") view: View) {
		selectGpgKeyCallback(gpgApi?.executeApi(Intent().apply {
			action = ACTION_GET_SIGN_KEY_ID
		}, null, null) ?: return)
	}

	fun copyToken(@Suppress("UNUSED_PARAMETER") view: View) {
		val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
		clipboard.setPrimaryClip(
			ClipData.newPlainText("OkcAgent auth token", AuthToken.getOrCreate(this))
		)
		Toast.makeText(this, R.string.msg_token_copied, Toast.LENGTH_SHORT).show()
	}

	fun setupTermux(@Suppress("UNUSED_PARAMETER") view: View) {
		MaterialAlertDialogBuilder(this)
			.setTitle(R.string.button_termux_setup)
			.setMessage(getString(R.string.text_termux_setup_message, TermuxSetup.script(this)))
			.setPositiveButton(R.string.button_termux_run) { _, _ ->
				if (ContextCompat.checkSelfPermission(this, TermuxSetup.PERMISSION_RUN_COMMAND) ==
					PackageManager.PERMISSION_GRANTED
				) {
					runTermuxSetup()
				} else {
					termuxPermissionLauncher.launch(TermuxSetup.PERMISSION_RUN_COMMAND)
				}
			}
			.setNeutralButton(R.string.button_termux_copy) { _, _ -> TermuxSetup.copyAndOpen(this) }
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}

	private fun runTermuxSetup() {
		try {
			TermuxSetup.run(this)
		} catch (e: Exception) {
			// SecurityException when Termux refuses, IllegalStateException if it cannot be started.
			showError(this, getString(R.string.error_termux_run, e.message))
		}
	}

	fun installProvider(@Suppress("UNUSED_PARAMETER") view: View) {
		val uri = "market://details?id=%s".format(getString(R.string.provider_package_id))
		try {
			startActivity(Intent(Intent.ACTION_VIEW, uri.toUri()))
		} catch (_: ActivityNotFoundException) {
			// Prevent the app from crashing when Play Store isn't installed.
		}
	}
}
