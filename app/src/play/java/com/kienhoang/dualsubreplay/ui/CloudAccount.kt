package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.VocabularyRepository
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

private enum class Action { LOGIN, SYNC, LOGOUT, DELETE }

private object Account {
    private val lock = Mutex()
    var working by mutableStateOf(false)
    var error by mutableStateOf<Int?>(null)
    var usage by mutableStateOf<Pair<Int, Int>?>(null)
    var connected by mutableStateOf(false)

    suspend fun run(
        context: Context,
        action: Action,
    ) {
        if (!lock.tryLock()) return
        val session = CloudSession(context.applicationContext)
        try {
            working = true
            error = null
            if (action == Action.LOGIN) session.login(context)
            withContext(Dispatchers.IO) {
                if (action == Action.LOGOUT || action == Action.DELETE) {
                    session.disconnect(action == Action.DELETE)
                    usage = null
                } else if (session.signedIn()) {
                    usage = session.sync()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: GetCredentialCancellationException) {
            // The picker was dismissed. Continue as a guest.
        } catch (_: DifferentOwner) {
            error = R.string.cloud_owner
        } catch (_: SessionEnded) {
            usage = null
            error = R.string.cloud_ended
        } catch (failure: Exception) {
            android.util.Log.w("CloudAccount", "Cloud $action failed: ${failure.message}")
            error = R.string.cloud_error
        } finally {
            connected = session.signedIn()
            working = false
            lock.unlock()
        }
    }
}

@Composable
internal fun CloudWelcome(firstLaunch: Boolean): Boolean {
    if (!cloudEnabled) return false
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("library_owner", Context.MODE_PRIVATE) }
    var welcome by remember { mutableStateOf(firstLaunch && !prefs.getBoolean("welcome", false)) }
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { Account.run(context, Action.SYNC) } }
    LaunchedEffect(context) {
        VocabularyRepository.get(context).words.collectLatest {
            delay(5000)
            if (Account.connected) Account.run(context, Action.SYNC)
        }
    }
    if (!welcome) return false

    fun finish() {
        prefs.edit().putBoolean("welcome", true).apply()
        welcome = false
    }
    val opacity = remember { Animatable(0f) }
    LaunchedEffect(Unit) { opacity.animateTo(1f, tween(450)) }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painterResource(R.drawable.ic_app_logo_mark),
                null,
                Modifier.size(84.dp).graphicsLayer { alpha = opacity.value },
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.navigation_tagline))
            Button(onClick = { finish() }) { Text(stringResource(R.string.onboarding_guide_get_started)) }
            AccountEntry(stringResource(R.string.cloud_login), ::finish)
        }
    }
    return true
}

@Composable
internal fun CloudAccountButton(search: String? = null) {
    if (!cloudEnabled) return
    val title = stringResource(R.string.cloud_account)
    if (search != null && !title.contains(search, ignoreCase = true)) return
    AccountEntry(search?.let { title })
}

@Composable
private fun AccountEntry(
    label: String?,
    onLogin: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    fun close() {
        open = false
        deleting = false
    }

    fun act(action: Action) {
        scope.launch {
            Account.run(context, action)
            if (action == Action.LOGIN && Account.connected) {
                close()
                onLogin()
            }
            if (action == Action.DELETE || action == Action.LOGOUT) deleting = false
        }
    }
    if (label == null) {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.Person, stringResource(R.string.cloud_account)) }
    } else {
        TextButton(onClick = { open = true }) { Text(label) }
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { close() },
        title = { DialogTitle(stringResource(R.string.cloud_account), ::close) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    deleting -> Text(stringResource(R.string.cloud_confirm))
                    !Account.connected -> Text(stringResource(R.string.cloud_consent))
                    else -> {
                        Account.usage?.let { Text(stringResource(R.string.cloud_count, it.first, it.second)) }
                        TextButton(
                            onClick = { act(Action.LOGOUT) },
                            enabled = !Account.working,
                        ) { Text(stringResource(R.string.cloud_logout)) }
                        TextButton(
                            onClick = { deleting = true },
                            enabled = !Account.working,
                        ) { Text(stringResource(R.string.cloud_delete)) }
                    }
                }
                Account.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val action =
                when {
                    deleting -> Action.DELETE
                    Account.connected -> Action.SYNC
                    else -> Action.LOGIN
                }
            val title =
                when (action) {
                    Action.DELETE -> R.string.cloud_delete
                    Action.SYNC -> R.string.cloud_sync
                    else -> R.string.cloud_google
                }
            Button(onClick = {
                act(action)
            }, enabled = !Account.working) {
                if (Account.working) {
                    androidx.compose.material3.CircularProgressIndicator(
                        Modifier.size(20.dp),
                    )
                } else {
                    Text(stringResource(title))
                }
            }
        },
    )
}

@Composable
internal fun CloudReminder() {
    if (!cloudEnabled || Account.connected) return
    val prefs = LocalContext.current.getSharedPreferences("library_owner", Context.MODE_PRIVATE)
    var hidden by remember { mutableStateOf(prefs.contains("owner") || prefs.getBoolean("dismissed", false)) }
    if (!hidden) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            AccountEntry(stringResource(R.string.cloud_login))
            CloseIconButton(onClose = {
                prefs.edit().putBoolean("dismissed", true).apply()
                hidden = true
            })
        }
    }
}
