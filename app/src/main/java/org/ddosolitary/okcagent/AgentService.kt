package org.ddosolitary.okcagent

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

abstract class AgentService : Service() {
	companion object {
		const val ACTION_RUN_AGENT = "org.ddosolitary.okcagent.action.RUN_AGENT"
		const val EXTRA_PROXY_PORT = "org.ddosolitary.okcagent.extra.PROXY_PORT"
		private const val RESULT_CODE_ERROR = 0
		private const val RESULT_CODE_SUCCESS = 1
		private const val RESULT_CODE_USER_INTERACTION_REQUIRED = 2
		private const val ACTION_RESULT_CALLBACK = "org.ddosolitary.okcagent.action.RESULT_CALLBACK"
		private const val ACTION_TERMINATE_SERVICE = "org.ddosolitary.okcagent.action.TERMINATE_SERVICE"
		private const val ACTION_SKIP_REQUEST = "org.ddosolitary.okcagent.action.SKIP_REQUEST"
		private const val EXTRA_RESULT_CODE = "result_code"
		private const val EXTRA_PENDING_INTENT = "intent"
		private const val EXTRA_PENDING_TOKEN = "org.ddosolitary.okcagent.extra.PENDING_TOKEN"
		private const val SKIP_REQUEST_CODE_OFFSET = 100000

		val lockObj = Object()
	}

	private class NullableIntentHolder(val intent: Intent?)
	private class ThreadContext(val thread: Thread, val queue: ArrayBlockingQueue<NullableIntentHolder>)
	class StreamStatus(var exception: Exception?)
	protected data class PendingRequestNotification(
		val content: String? = null,
		val allowSkip: Boolean = false
	)

	private val threadMap = mutableMapOf<Int, ThreadContext>()
	private val pendingTokens = ConcurrentHashMap<Int, Long>()
	private val pendingTokenCounter = AtomicLong()
	private var exited = false

	private fun checkServiceExit() {
		if (threadMap.isEmpty()) stopSelf()
	}

	protected fun checkThreadExit(port: Int) {
		if (!Thread.interrupted()) {
			Handler(mainLooper).post {
				threadMap.remove(port)
				if (!exited) checkServiceExit()
			}
		}
	}

	protected abstract fun getErrorMessage(intent: Intent): String?

	protected abstract fun runAgent(port: Int, intent: Intent)

	protected fun callApi(
		executeApi: (Intent) -> Intent?,
		req: Intent,
		port: Int,
		stat: StreamStatus?,
		pendingNotification: PendingRequestNotification? = null
	): Intent? {
		var reqIntent = req
		while (true) {
			val resIntent = synchronized(lockObj) {
				executeApi(reqIntent)!!
			}
			stat?.exception?.let { throw it }
			when (resIntent.getIntExtra(EXTRA_RESULT_CODE, RESULT_CODE_ERROR)) {
				RESULT_CODE_SUCCESS -> return resIntent
				RESULT_CODE_USER_INTERACTION_REQUIRED -> {
					val pendingToken = pendingTokenCounter.incrementAndGet()
					pendingTokens[port] = pendingToken
					val runnerIntent = Intent(this, IntentRunnerActivity::class.java).apply {
						action = IntentRunnerActivity.ACTION_RUN_PENDING_INTENT
						flags = Intent.FLAG_ACTIVITY_NEW_TASK
						putExtra(
							IntentRunnerActivity.EXTRA_API_INTENT,
							IntentCompat.getParcelableExtra(resIntent, EXTRA_PENDING_INTENT, PendingIntent::class.java)
						)
						putExtra(
							IntentRunnerActivity.EXTRA_CALLBACK_INTENT,
							Intent(this@AgentService, this@AgentService.javaClass).apply {
								action = ACTION_RESULT_CALLBACK
								putExtra(EXTRA_PROXY_PORT, port)
								putExtra(EXTRA_PENDING_TOKEN, pendingToken)
							}
						)
					}
					val defaultContent = getString(R.string.notification_auth_content)
					val content = pendingNotification?.content ?: defaultContent
					val bigText = if (pendingNotification?.content != null) {
						"${pendingNotification.content}\n$defaultContent"
					} else defaultContent
					val builder = NotificationCompat.Builder(this, getString(R.string.channel_id_auth))
						.setPriority(NotificationCompat.PRIORITY_HIGH)
						.setSmallIcon(R.drawable.ic_key)
						.setContentTitle(getString(R.string.notification_auth_title))
						.setContentText(content)
						.setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
						.setAutoCancel(true)
						.setOngoing(true)
					val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
						val pi = PendingIntent.getActivity(this, port, runnerIntent, pendingFlags)
						builder.setContentIntent(pi)
					}
					if (pendingNotification?.allowSkip == true) {
						val skipIntent = Intent(this, this@AgentService.javaClass).apply {
							action = ACTION_SKIP_REQUEST
							putExtra(EXTRA_PROXY_PORT, port)
							putExtra(EXTRA_PENDING_TOKEN, pendingToken)
						}
						val skipPi = PendingIntent.getService(
							this,
							port + SKIP_REQUEST_CODE_OFFSET,
							skipIntent,
							pendingFlags
						)
						builder.addAction(R.drawable.ic_cross, getString(R.string.action_skip), skipPi)
					}
					val notification = builder.build()
					val notificationManager =
						getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
						notificationManager.notify(port, notification)
					} else {
						if (pendingNotification?.allowSkip == true) {
							notificationManager.notify(port, notification)
						}
						startActivity(runnerIntent)
					}
					val holder = threadMap[port]!!.queue.take()
					if (pendingTokens[port] == pendingToken) pendingTokens.remove(port)
					reqIntent = holder.intent ?: return null
				}
				RESULT_CODE_ERROR -> {
					showError(this, getErrorMessage(resIntent) ?: getString(R.string.error_api))
					return null
				}
			}
		}
	}

	protected fun startForeground(title: Int, text: Int, idRes: Int) {
		val id = resources.getInteger(idRes)
		val intent = Intent(this, this.javaClass).apply { action = ACTION_TERMINATE_SERVICE }
		val pi = PendingIntent.getService(
			this, id, intent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
		val notification = NotificationCompat.Builder(this, getString(R.string.channel_id_service))
			.setPriority(NotificationCompat.PRIORITY_MIN)
			.setSmallIcon(R.drawable.ic_key)
			.setContentTitle(getString(title))
			.setContentText(getString(text))
			.addAction(R.drawable.ic_stop, getString(R.string.text_terminate), pi)
			.build()
		val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
			ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
		} else 0
		ServiceCompat.startForeground(this, id, notification, type)
	}

	override fun onBind(intent: Intent): IBinder? = null

	override fun onCreate() {
		super.onCreate()
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			val serviceChannel = NotificationChannel(
				getString(R.string.channel_id_service),
				getString(R.string.channel_service),
				NotificationManager.IMPORTANCE_MIN
			)
			val authChannel = NotificationChannel(
				getString(R.string.channel_id_auth),
				getString(R.string.channel_auth),
				NotificationManager.IMPORTANCE_HIGH
			)
			val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
			mgr.createNotificationChannel(serviceChannel)
			mgr.createNotificationChannel(authChannel)
		}
	}

	override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
		val port = intent.getIntExtra(EXTRA_PROXY_PORT, -1)
		when (intent.action) {
			ACTION_RUN_AGENT -> {
				if (!threadMap.containsKey(port)) {
					threadMap[port] = ThreadContext(
						thread { runAgent(port, intent) },
						ArrayBlockingQueue(1)
					)
				} else checkServiceExit()
			}
			ACTION_RESULT_CALLBACK -> {
				val token = intent.getLongExtra(EXTRA_PENDING_TOKEN, -1L)
				val ctx = threadMap[port]
				if (ctx != null && pendingTokens[port] == token) {
					NotificationManagerCompat.from(this).cancel(port)
					ctx.queue.offer(
						NullableIntentHolder(
							IntentCompat.getParcelableExtra(
								intent,
								IntentRunnerActivity.EXTRA_RESULT_INTENT,
								Intent::class.java
							)
						)
					)
				} else if (ctx == null) {
					checkServiceExit()
				}
			}
			ACTION_SKIP_REQUEST -> {
				val token = intent.getLongExtra(EXTRA_PENDING_TOKEN, -1L)
				val ctx = threadMap[port]
				if (ctx != null && pendingTokens[port] == token) {
					pendingTokens.remove(port)
					ctx.queue.offer(NullableIntentHolder(null))
					NotificationManagerCompat.from(this).cancel(port)
				}
			}
			ACTION_TERMINATE_SERVICE -> stopSelf()
		}
		return START_NOT_STICKY
	}

	override fun onDestroy() {
		exited = true
		startActivity(Intent(this, IntentRunnerActivity::class.java).apply {
			flags = Intent.FLAG_ACTIVITY_NEW_TASK
			action = IntentRunnerActivity.ACTION_FINISH
		})
		for ((_, ctx) in threadMap) {
			ctx.thread.interrupt()
		}
		for ((_, ctx) in threadMap) {
			ctx.thread.join(3000)
		}
		super.onDestroy()
	}
}
