package com.homoauctus.alterego.hh.ui.settings

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homoauctus.alterego.hh.app.MissionJournal
import com.homoauctus.alterego.hh.app.MissionRecord
import com.homoauctus.alterego.hh.app.MissionState
import com.homoauctus.alterego.hh.i18n.tr
import com.homoauctus.alterego.hh.security.ActionAudit
import com.homoauctus.alterego.hh.security.ActionAuditRecord
import com.homoauctus.alterego.hh.security.AppAccessMode
import com.homoauctus.alterego.hh.security.AppAccessRule
import com.homoauctus.alterego.hh.security.AppCapability
import com.homoauctus.alterego.hh.security.EncryptedAppAccessPolicyStore
import com.homoauctus.alterego.hh.security.ToolPerformanceTracker
import com.homoauctus.alterego.hh.security.ToolPerformanceSummary
import com.homoauctus.alterego.hh.ui.theme.pu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private data class LaunchableApp(val packageName: String, val label: String)

/** User-controlled restrictions for screen observation/control, plus metadata-only action and mission diagnostics. */
@Composable
fun AppAccessScreen(
    policy: EncryptedAppAccessPolicyStore,
    audit: ActionAudit,
    performance: ToolPerformanceTracker,
    missions: MissionJournal,
    resumeTick: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<LaunchableApp>>(emptyList()) }
    var rules by remember { mutableStateOf<List<AppAccessRule>>(emptyList()) }
    var actions by remember { mutableStateOf<List<ActionAuditRecord>>(emptyList()) }
    var missionRows by remember { mutableStateOf<List<MissionRecord>>(emptyList()) }
    var timings by remember { mutableStateOf<List<ToolPerformanceSummary>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(resumeTick) {
        try {
            apps = withContext(Dispatchers.IO) {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                context.packageManager.queryIntentActivities(intent, 0)
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        if (pkg == context.packageName) return@mapNotNull null
                        val label = runCatching { info.loadLabel(context.packageManager).toString() }.getOrDefault(pkg)
                        LaunchableApp(pkg, label)
                    }
                    .distinctBy { it.packageName }
                    .sortedBy { it.label.lowercase() }
            }
            rules = policy.allRules()
            actions = audit.recent(60)
            missionRows = missions.recent(20)
            timings = performance.summaries()
            loadError = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: tr("Could not load security information", "보안 정보를 불러오지 못했어요")
        }
    }

    Column(modifier.fillMaxSize().background(c.bg)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text(tr("Back", "뒤로"), color = c.text) }
            Text(
                tr("App access & diagnostics", "앱 접근 및 진단"),
                Modifier.weight(1f), color = c.text, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(44.dp))
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    tr("Per-app restrictions", "앱별 제한"),
                    color = c.text, fontWeight = FontWeight.Bold,
                )
                Text(
                    tr(
                        "Unconfigured apps keep the existing behaviour. For each app, choose whether HH may read its screen or interact with it. ASK displays a confirmation before that access. These rules do not replace Android permissions.",
                        "설정하지 않은 앱은 기존 방식대로 작동해요. 앱마다 화면 읽기와 조작을 허용할지 선택할 수 있어요. 확인은 접근 전에 사용자에게 물어봐요. 이 규칙은 Android 권한을 대신하지 않아요.",
                    ),
                    color = c.textSub,
                )
            }
            if (loadError != null) item { Text(loadError!!, color = c.danger) }
            items(apps, key = { it.packageName }) { app ->
                val rule = rules.firstOrNull { it.packageName == app.packageName } ?: AppAccessRule(app.packageName)
                Card(colors = CardDefaults.cardColors(containerColor = c.surface), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(app.label, color = c.text, fontWeight = FontWeight.SemiBold)
                        Text(app.packageName, color = c.textSub)
                        Spacer(Modifier.height(8.dp))
                        AccessModeRow(
                            label = tr("Read screen", "화면 읽기"),
                            mode = rule.screenRead,
                            onMode = { mode ->
                                scope.launch {
                                    try {
                                        policy.setMode(app.packageName, AppCapability.SCREEN_READ, mode)
                                        rules = policy.allRules()
                                        loadError = null
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        loadError = e.message ?: tr("Could not save app access rule", "앱 접근 규칙을 저장하지 못했어요")
                                    }
                                }
                            },
                        )
                        AccessModeRow(
                            label = tr("Control screen", "화면 조작"),
                            mode = rule.screenControl,
                            onMode = { mode ->
                                scope.launch {
                                    try {
                                        policy.setMode(app.packageName, AppCapability.SCREEN_CONTROL, mode)
                                        rules = policy.allRules()
                                        loadError = null
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        loadError = e.message ?: tr("Could not save app access rule", "앱 접근 규칙을 저장하지 못했어요")
                                    }
                                }
                            },
                        )
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = c.line)
                Spacer(Modifier.height(8.dp))
                Text(tr("Recent actions", "최근 작업 기록"), color = c.text, fontWeight = FontWeight.Bold)
                Text(
                    tr("Encrypted metadata only: tool name, app package, result and duration. Message text, arguments and screenshots are not stored here.", "암호화된 메타데이터만 저장해요: 도구 이름, 앱 패키지, 결과, 소요 시간. 메시지, 인수, 화면 이미지는 저장하지 않아요."),
                    color = c.textSub,
                )
            }
            if (actions.isEmpty()) item { Text(tr("No recorded actions yet", "기록된 작업이 아직 없어요"), color = c.textSub) }
            items(actions) { record ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(record.tool, color = c.text, fontWeight = FontWeight.Medium)
                        Text(record.outcome.name, color = c.textSub)
                    }
                    Text(
                        "${record.packageName ?: "—"} · ${record.durationMs} ms · ${DateFormat.getDateTimeInstance().format(Date(record.timestampMs))}",
                        color = c.textSub,
                    )
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = c.line)
                Spacer(Modifier.height(8.dp))
                Text(tr("Tool performance (this session)", "도구 성능 (현재 실행 세션)"), color = c.text, fontWeight = FontWeight.Bold)
            }
            items(timings, key = { it.tool }) { metric ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(metric.tool, color = c.text)
                        Text(tr("${metric.calls} calls · ${metric.failures} failures", "${metric.calls}회 · 실패 ${metric.failures}회"), color = c.textSub)
                    }
                    Text(tr("avg ${metric.averageMs} ms · p95 ${metric.p95Ms} ms", "평균 ${metric.averageMs} ms · p95 ${metric.p95Ms} ms"), color = c.textSub)
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = c.line)
                Spacer(Modifier.height(8.dp))
                Text(tr("Mission recovery history", "작업 복구 기록"), color = c.text, fontWeight = FontWeight.Bold)
                Text(tr("Interrupted missions are recorded for review. HH never replays their last action automatically.", "중단된 작업은 확인할 수 있도록 기록돼요. HH는 마지막 동작을 자동으로 다시 실행하지 않아요."), color = c.textSub)
            }
            if (missionRows.isEmpty()) item { Text(tr("No mission history yet", "작업 기록이 아직 없어요"), color = c.textSub) }
            items(missionRows, key = { it.id }) { mission ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("${mission.source} · ${mission.checkpointCount} ${tr("checkpoints", "단계")}", color = c.text)
                        Text("${mission.conversationId?.let { "Conversation $it" } ?: "—"} · ${DateFormat.getDateTimeInstance().format(Date(mission.startedAt))}", color = c.textSub)
                    }
                    Text(mission.state.label(), color = c.textSub)
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun AccessModeRow(label: String, mode: AppAccessMode, onMode: (AppAccessMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = pu.text)
        TextButton(onClick = { expanded = true }) { Text(mode.label(), color = pu.text) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AppAccessMode.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.label()) },
                    onClick = { expanded = false; onMode(choice) },
                )
            }
        }
    }
}

private fun AppAccessMode.label(): String = when (this) {
    AppAccessMode.ALLOW -> tr("Allow", "허용")
    AppAccessMode.ASK -> tr("Ask", "확인")
    AppAccessMode.BLOCK -> tr("Block", "차단")
}

private fun MissionState.label(): String = when (this) {
    MissionState.RUNNING -> tr("Running", "실행 중")
    MissionState.FINISHED -> tr("Finished", "완료")
    MissionState.FAILED -> tr("Failed", "실패")
    MissionState.CANCELLED -> tr("Stopped", "중지됨")
    MissionState.INTERRUPTED -> tr("Interrupted", "중단됨")
}
