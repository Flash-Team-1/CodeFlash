package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiListingState
import dev.ide.ui.backend.UiModerationQueue
import dev.ide.ui.backend.UiPendingSubmission
import dev.ide.ui.backend.UiReportedContent
import dev.ide.ui.backend.UiSubmissionCheckout
import dev.ide.ui.components.Chip
import dev.ide.ui.components.Eyebrow
import dev.ide.ui.components.LinearProgressIndicator
import dev.ide.ui.components.PillChip
import dev.ide.ui.distinctKeys
import dev.ide.ui.generated.resources.*
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.itemsKeyed
import dev.ide.ui.platform.PlatformBackHandler
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import dev.ide.ui.generated.resources.moderation_report_publisher
import dev.ide.ui.generated.resources.moderation_item_archived
import dev.ide.ui.generated.resources.moderation_item_held
import dev.ide.ui.generated.resources.moderation_item_removed
import dev.ide.ui.generated.resources.mod_ban
import dev.ide.ui.generated.resources.mod_unban
import dev.ide.ui.generated.resources.mod_open_reports
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.ide.ui.dialog.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.produceState
import androidx.compose.ui.layout.ContentScale
import dev.ide.ui.backend.UiAdminPaymentRequest
import dev.ide.ui.backend.UiAdminPlan
import dev.ide.ui.backend.UiAdminFeature
import dev.ide.ui.backend.UiAdminLogEntry
import dev.ide.ui.backend.UiAdminPlugin
import dev.ide.ui.backend.UiAdminRelease
import dev.ide.ui.backend.UiAdminStoreItem
import dev.ide.ui.backend.UiAdminUser
import dev.ide.ui.backend.UiStoreAnnouncement
import dev.ide.ui.backend.UiListingEdit
import dev.ide.ui.backend.UiManagedPublisher
import dev.ide.ui.backend.UiPublisherPage
import dev.ide.ui.backend.UiRenewalRequest
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.learn_hidden_label
import dev.ide.ui.generated.resources.learn_hide
import dev.ide.ui.generated.resources.learn_keep
import dev.ide.ui.generated.resources.learn_reports_n
import dev.ide.ui.generated.resources.learn_reports_title

/**
 * Reviewing what people have published to the store, from inside the IDE.
 *
 * A moderator is an ordinary signed-in account whose uuid is in `store_admins`. **Nothing here is what
 * permits anything**: every call behind this screen is re-checked against `store_admins` by the database
 * and refused for anyone else. The entry point is hidden from everybody else because a page of buttons that
 * all fail is worse than no page, not because hiding it is the protection.
 *
 * The hub is an overview (what is waiting, how long the oldest has waited, how many reports are open) over
 * four lists: the queue, reports, Learn reports and recent decisions. Tapping a submission opens
 * [SubmissionReview], a page that shows the listing as the store will draw it, its checks, details and
 * files, with the decision and a Download pinned under it. Deciding moves straight on to the next
 * submission, so working the queue is a loop of read, decide, next.
 *
 * What a decision costs is stated rather than softened: approving copies the archive into the public
 * bucket, publishes the listing with whatever text the version proposed, and tells its publisher it is
 * live. Rejecting sends them the note and nothing else, which is why the note is required.
 */
@Composable
fun ModerationScreen(
    backend: IdeBackend,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens a published listing by its slug, for a report about one. */
    onOpenItem: (String) -> Unit = {},
    /** Opens a publisher's public page by handle. */
    onOpenPublisher: (String) -> Unit = {},
    /** Opens a downloaded review copy (a project root path) in the editor. */
    onOpenProject: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(ModerationTab.Queue) }
    var epoch by remember { mutableStateOf(0) }
    var queue by remember { mutableStateOf(UiModerationQueue(loading = true)) }
    var reports by remember { mutableStateOf<List<UiReportedContent>>(emptyList()) }
    var learnReports by remember { mutableStateOf<List<dev.ide.ui.backend.UiLearnReport>>(emptyList()) }
    var publishers by remember { mutableStateOf(UiPublisherPage()) }
    var renewals by remember { mutableStateOf<List<UiRenewalRequest>>(emptyList()) }
    var payments by remember { mutableStateOf<List<UiAdminPaymentRequest>>(emptyList()) }
    var plans by remember { mutableStateOf<List<UiAdminPlan>>(emptyList()) }
    var features by remember { mutableStateOf<List<UiAdminFeature>>(emptyList()) }
    var releases by remember { mutableStateOf<List<UiAdminRelease>>(emptyList()) }
    var plugins by remember { mutableStateOf<List<UiAdminPlugin>>(emptyList()) }
    var users by remember { mutableStateOf<List<UiAdminUser>>(emptyList()) }
    var items by remember { mutableStateOf<List<UiAdminStoreItem>>(emptyList()) }
    var adminLog by remember { mutableStateOf<List<UiAdminLogEntry>>(emptyList()) }
    var announcements by remember { mutableStateOf<List<UiStoreAnnouncement>>(emptyList()) }
    var verifiedPlusRequests by remember { mutableStateOf<List<dev.ide.ui.backend.UiVerificationReviewRequest>>(emptyList()) }
    var verifiedPlusClaims by remember { mutableStateOf<List<dev.ide.ui.backend.UiProjectOwnershipClaim>>(emptyList()) }
    // A refusal, kept as the backend wrote it: "was already approved" is what a second moderator sees, and
    // paraphrasing it would lose the only part that explains anything.
    var notice by remember { mutableStateOf<String?>(null) }
    // The last decision that went through, said back once so moving on to the next one is not silent.
    var decided by remember { mutableStateOf<Decided?>(null) }
    var banning by remember { mutableStateOf<UiReportedContent?>(null) }
    var working by remember { mutableStateOf(false) }
    // The submission open in the review page, by version id: the queue reloads after every decision, and the
    // object it was opened with would go stale while the id does not.
    var reviewing by remember { mutableStateOf<String?>(null) }
    // Review copies by version id, kept here so leaving a submission and coming back finds its download.
    val checkouts = remember { mutableStateMapOf<String, CheckoutState>() }
    // Not a permission check (see above). This route is reachable BY NAME from a notification target, so
    // the screen refuses for itself rather than trusting that its entry point is hidden.
    val allowed = remember { backend.store.moderationAvailable() && backend.store.isModerator() }
    val canDownload = remember { backend.store.canCheckOutSubmissions() }

    LaunchedEffect(epoch) {
        if (!allowed) return@LaunchedEffect
        queue = queue.copy(loading = true, error = null)
        queue = runCatching { backend.store.reviewQueue() }
            .getOrElse { UiModerationQueue(error = it.message ?: "The review queue could not be read") }
        // Decided elsewhere (the web page, a second moderator): back to the hub rather than a stale page.
        val open = reviewing
        if (open != null && queue.error == null && queue.pending.none { it.versionId == open }) reviewing = null
        reports = runCatching { backend.store.openReports() }.getOrDefault(emptyList())
        learnReports = runCatching { backend.learn.reportQueue() }.getOrNull().orEmpty()
        publishers = runCatching { backend.store.managedPublishers() }
            .getOrElse { UiPublisherPage(error = it.message ?: "The publishers could not be read") }
        renewals = runCatching { backend.store.renewalRequests() }.getOrDefault(emptyList())
        payments = runCatching { backend.store.paymentRequestsForReview() }.getOrDefault(emptyList())
        plans = runCatching { backend.store.adminPlans() }.getOrDefault(emptyList())
        features = runCatching { backend.store.adminFeatures() }.getOrDefault(emptyList())
        releases = runCatching { backend.store.adminReleases() }.getOrDefault(emptyList())
        plugins = runCatching { backend.store.adminPlugins() }.getOrDefault(emptyList())
        users = runCatching { backend.store.adminUsers() }.getOrDefault(emptyList())
        items = runCatching { backend.store.adminItems() }.getOrDefault(emptyList())
        adminLog = runCatching { backend.store.actionLog() }.getOrDefault(emptyList())
        announcements = runCatching { backend.store.announcements() }.getOrDefault(emptyList())
        verifiedPlusRequests = runCatching { backend.store.adminVerifiedPlusRequests() }.getOrDefault(emptyList())
        verifiedPlusClaims = runCatching { backend.store.adminPublisherOwnershipClaims() }.getOrDefault(emptyList())
    }

    /** Run an action, show a refusal if there is one, and reload either way: the queue moved regardless. */
    fun decide(onSuccess: () -> Unit = {}, action: suspend () -> String?) {
        if (working) return
        working = true
        notice = null
        scope.launch {
            val refusal = runCatching { action() }.getOrElse { it.message ?: "That did not go through" }
            notice = refusal
            if (refusal == null) onSuccess()
            working = false
            epoch++
        }
    }

    PlatformBackHandler(enabled = reviewing != null) { reviewing = null }

    val pending = queue.pending
    val current = reviewing?.let { id -> pending.firstOrNull { it.versionId == id } }
    if (allowed && current != null) {
        val index = pending.indexOf(current)
        // Where a decision moves on to: the next one, or the one before when this was the last.
        val after = (pending.getOrNull(index + 1) ?: pending.getOrNull(index - 1))?.versionId
        val title = current.asStoreItem().title
        SubmissionReview(
            backend = backend,
            submission = current,
            position = index + 1,
            total = pending.size,
            working = working || queue.loading,
            notice = notice ?: decided?.let { decidedText(it) },
            onDismissNotice = { notice = null; decided = null },
            checkout = checkouts[current.versionId] ?: CheckoutState.Idle,
            onBack = { reviewing = null },
            onPrevious = pending.getOrNull(index - 1)?.let { p -> { reviewing = p.versionId } },
            onNext = pending.getOrNull(index + 1)?.let { n -> { reviewing = n.versionId } },
            onApprove = { note, clearIcon ->
                decide(onSuccess = { decided = Decided(true, title, current.version); reviewing = after }) {
                    backend.store.approveSubmission(current.versionId, note, clearIconIfMissing = clearIcon)
                }
            },
            onReject = { note ->
                decide(onSuccess = { decided = Decided(false, title, current.version); reviewing = after }) {
                    backend.store.rejectSubmission(current.versionId, note)
                }
            },
            onDownload = if (canDownload) ({
                val id = current.versionId
                checkouts[id] = CheckoutState.Working
                scope.launch {
                    val result = runCatching { backend.store.checkOutSubmission(id) }
                        .getOrElse { UiSubmissionCheckout(message = it.message ?: "The download failed") }
                    checkouts[id] = result.rootPath?.let { CheckoutState.Done(it) }
                        ?: CheckoutState.Failed(result.message ?: "The download failed")
                }
            }) else null,
            onOpenProject = onOpenProject,
            onOpenPublisher = onOpenPublisher,
        )
        return
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            DetailTopBar(
                title = stringResource(Res.string.moderation_title),
                isSaved = false,
                onBack = onBack,
            )
            if (!allowed) {
                NotAModerator()
                return@Column
            }
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                val now = remember(epoch) { dev.ide.ui.platform.nowMillis() }
                QueueStats(
                    waiting = queue.pendingCount.coerceAtLeast(pending.size),
                    oldest = pending.minOfOrNull { it.submittedAtMs.takeIf { ms -> ms > 0 } ?: Long.MAX_VALUE }
                        ?.takeIf { it != Long.MAX_VALUE }?.let { waitedLabel(it, now) },
                    reports = reports.size + learnReports.size,
                    onWaiting = { tab = ModerationTab.Queue },
                    onReports = { tab = ModerationTab.Reports },
                )
                ModerationTabs(tab, pending.size, reports.size, learnReports.size, renewals.size, payments.size, verifiedPlusRequests.size + verifiedPlusClaims.size) { tab = it }
                if (queue.loading || working) LinearProgressIndicator(Modifier.fillMaxWidth())
                (notice ?: decided?.let { decidedText(it) })?.let { text ->
                    ReviewNotice(text, onDismiss = { notice = null; decided = null }, error = notice != null)
                }

                when (tab) {
                    ModerationTab.Queue -> QueueList(
                        backend = backend,
                        queue = queue,
                        now = now,
                        onOpen = { reviewing = it.versionId; decided = null; notice = null },
                        onReload = { epoch++ },
                    )

                    ModerationTab.Reports -> ReportList(
                        reports = reports,
                        enabled = !working,
                        onOpenItem = onOpenItem,
                        onHide = { report, hidden ->
                            val slug = report.itemSlug ?: return@ReportList
                            val author = report.reviewAuthorId ?: return@ReportList
                            decide { backend.store.setReviewHidden(slug, author, hidden) }
                        },
                        onResolve = { report, actioned ->
                            decide { backend.store.resolveReport(report.reportId, actioned) }
                        },
                        onOpenPublisher = onOpenPublisher,
                        onBan = { report, banned ->
                            val handle = report.publisherHandle ?: return@ReportList
                            if (banned) banning = report
                            else decide { backend.store.setPublisherBanned(handle, false) }
                        },
                    )

                    ModerationTab.Learn -> LearnReportList(
                        reports = learnReports,
                        enabled = !working,
                        onResolve = { report, hide -> decide { backend.learn.resolveReport(report.id, hide) } },
                    )

                    ModerationTab.History -> HistoryList(queue.recent)

                    ModerationTab.Verify -> VerifyList(
                        backend = backend,
                        page = publishers,
                        enabled = !working,
                        onSet = { publisher, mode, days ->
                            decide { backend.store.setPublisherVerified(publisher.userId, mode, days) }
                        },
                    )

                    ModerationTab.Requests -> RenewalList(
                        requests = renewals,
                        enabled = !working,
                        onOpenPublisher = onOpenPublisher,
                        onDone = { id -> decide { backend.store.markRenewalHandled(id) } },
                        onVerify = { req ->
                            decide {
                                val failure = backend.store.setPublisherVerified(req.userId, "days", 30)
                                failure ?: backend.store.markRenewalHandled(req.id)
                            }
                        },
                    )

                    ModerationTab.Payments -> PaymentsList(
                        plans = plans,
                        payments = payments,
                        enabled = !working,
                        onConfirm = { id -> decide { backend.store.confirmPayment(id) } },
                        onReject = { id, note -> decide { backend.store.rejectPayment(id, note) } },
                        onSavePlan = { code, price, list, active ->
                            decide { backend.store.setPlan(code, price, list, active) }
                        },
                    )

                    ModerationTab.Features -> FeaturesList(
                        features = features,
                        enabled = !working,
                        onSave = { key, on, percent, audience, ids ->
                            decide { backend.store.setFeature(key, on, percent, audience, ids) }
                        },
                    )

                    ModerationTab.Updates -> ReleasesList(
                        releases = releases,
                        enabled = !working,
                        onPublish = { code, name, channel, url, notes, percent, audience, mandatory ->
                            decide { backend.store.publishRelease(code, name, channel, url, notes, percent, audience, mandatory) }
                        },
                        onEdit = { id, on, percent, audience, mandatory ->
                            decide { backend.store.setRelease(id, on, percent, audience, mandatory) }
                        },
                        onDelete = { id -> decide { backend.store.deleteRelease(id) } },
                    )

                    ModerationTab.Plugins -> PluginsList(
                        plugins = plugins,
                        enabled = !working,
                        onSave = { id, name, version, url, page, tagline, description, publisher ->
                            decide { backend.store.upsertPlugin(id, name, version, url, page, tagline, description, publisher) }
                        },
                        onDelete = { id -> decide { backend.store.deletePlugin(id) } },
                    )

                    ModerationTab.Users -> UsersList(
                        users = users,
                        enabled = !working,
                        onBan = { user, ban -> decide { backend.store.setBanned(user.userId, ban) } },
                        onAdmin = { user, admin -> decide { backend.store.setAdmin(user.userId, admin) } },
                    )

                    ModerationTab.Items -> ItemsList(
                        items = items,
                        enabled = !working,
                        onStatus = { item, status -> decide { backend.store.setItemStatus(item.id, status) } },
                        onDelete = { item -> decide { backend.store.deleteItem(item.id) } },
                    )

                    ModerationTab.Announcements -> AnnouncementsPanel(
                        notices = announcements,
                        enabled = !working,
                        onSend = { draft ->
                            decide {
                                backend.store.sendAnnouncement(
                                    title = draft.title,
                                    body = draft.body,
                                    level = draft.level,
                                    audience = draft.audience,
                                    handle = draft.handle.takeIf { draft.audience == "user" },
                                    link = draft.link.takeIf { it.isNotBlank() },
                                )
                            }
                        },
                        onToggle = { notice -> decide { backend.store.setAnnouncementActive(notice.id, !notice.active) } },
                    )

                    ModerationTab.VerifiedPlus -> VerifiedPlusAdminPanel(
                        users = users,
                        requests = verifiedPlusRequests,
                        claims = verifiedPlusClaims,
                        enabled = !working,
                        onRefreshRequests = { verifiedPlusRequests = runCatching { backend.store.adminVerifiedPlusRequests() }.getOrDefault(emptyList()) },
                        onReview = { id, approved -> decide { backend.store.adminReviewVerifiedPlusRequest(id, approved, if (approved) null else "Rejected by moderator") } },
                        onReviewClaim = { id, approved -> decide { backend.store.reviewPublisherOwnershipClaim(id, approved) } },
                        onGrant = { userId, feature, expiry -> decide { backend.store.adminGrantVerifiedPlus(userId, feature, expiry) } },
                        onRevoke = { id -> decide { backend.store.adminRevokeVerifiedPlus(id, "Revoked by moderator") } },
                        onLoadEntitlements = { userId -> backend.store.adminVerifiedPlusEntitlements(userId) },
                        onSearchUsers = { query -> backend.store.adminUsers(query) },
                        reloadKey = epoch,
                    )
                    ModerationTab.Log -> LogList(entries = adminLog)
                }
            }
        }
    }

    banning?.let { report ->
        val handle = report.publisherHandle
        ConfirmBanDialog(
            name = report.publisherName ?: handle.orEmpty(),
            onDismiss = { banning = null },
        ) {
            banning = null
            if (handle != null) decide { backend.store.setPublisherBanned(handle, true) }
        }
    }
}

/** A decision that went through, for the line that says so. */
private data class Decided(val approved: Boolean, val title: String, val version: String)

@Composable
private fun decidedText(d: Decided): String =
    stringResource(if (d.approved) Res.string.mod_done_approved else Res.string.mod_done_rejected, d.title, d.version)

@Composable
private fun VerifiedPlusAdminPanel(
    users: List<UiAdminUser>,
    requests: List<dev.ide.ui.backend.UiVerificationReviewRequest>,
    claims: List<dev.ide.ui.backend.UiProjectOwnershipClaim>,
    enabled: Boolean,
    onRefreshRequests: () -> Unit,
    onReview: (String, Boolean) -> Unit,
    onReviewClaim: (String, Boolean) -> Unit,
    onGrant: (String, String, String?) -> Unit,
    onRevoke: (String) -> Unit,
    onLoadEntitlements: suspend (String) -> List<dev.ide.ui.backend.UiPublisherEntitlement>,
    onSearchUsers: suspend (String?) -> List<UiAdminUser>,
    reloadKey: Int,
) {
    val c = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<UiAdminUser?>(null) }
    var feature by remember { mutableStateOf("premium_profile") }
    var expiry by remember { mutableStateOf("") }
    var entitlements by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherEntitlement>>(emptyList()) }
    var loadingGrants by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<UiAdminUser>>(emptyList()) }
    var searchingUsers by remember { mutableStateOf(false) }
    var searchedUsers by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val options = listOf(
        Triple("premium_profile", "الملف الشخصي المميز", "بانر وثيم ونبذة وروابط ومعرض أعمال."),
        Triple("advanced_analytics", "التحليلات المتقدمة", "إحصائيات أداء الحساب والمشاريع."),
        Triple("featured_content", "المحتوى المميز", "إبراز المشاريع والمحتوى في صفحات الناشر."),
        Triple("profile_themes", "ثيمات الملف الشخصي", "تخصيص ألوان ومظهر صفحة الناشر."),
        Triple("publisher_studio", "استوديو الناشر", "لوحة إدارة أدوات الناشر."),
        Triple("release_manager", "إدارة الإصدارات", "ربط وإدارة إصدارات المشاريع."),
        Triple("download_insights", "إحصائيات التنزيلات", "تفاصيل التنزيلات الفريدة والإجمالية."),
        Triple("publisher_announcements", "إعلانات الناشر", "نشر إعلانات ومتابعة قراءاتها."),
        Triple("team_management", "إدارة الفريق", "دعوة أعضاء وتحديد أدوار وصلاحيات."),
        Triple("exclusive_posts", "المنشورات الحصرية", "نشر محتوى حصري لجمهور محدد."),
        Triple("priority_messages", "أولوية الرسائل", "أولوية في مسار الرسائل والدعم داخل التطبيق."),
        Triple("developer_portfolio", "معرض أعمال المطور", "صفحة Portfolio عامة للمطور."),
        Triple("developer_api", "واجهة Developer API", "مفاتيح API ونطاقات وصول."),
        Triple("github_sync", "مزامنة GitHub", "ربط المستودعات ومزامنة الإصدارات العامة."),
        Triple("verified_collections", "المجموعات الموثقة", "إنشاء مجموعات مشاريع موثقة وترتيبها."),
        Triple("ownership_protection", "حماية ملكية المشاريع", "طلبات إثبات ملكية ومراجعتها."),
    )
    LaunchedEffect(selected?.userId, reloadKey) {
        val userId = selected?.userId
        if (userId == null) {
            entitlements = emptyList()
        } else {
            loadingGrants = true
            entitlements = runCatching { onLoadEntitlements(userId) }.getOrDefault(emptyList())
            loadingGrants = false
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(shape = RoundedCornerShape(24.dp), color = c.primaryContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Verified+ Control Center", style = MaterialTheme.typography.titleLarge, color = c.onPrimaryContainer)
                Text("مراجعة طلبات التوثيق وإدارة صلاحيات كل ناشر بشكل مستقل.", style = MaterialTheme.typography.bodyMedium, color = c.onPrimaryContainer)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("16 ميزة متاحة", fill = c.surface, textColor = c.onSurface)
                    Chip("${requests.size} طلب معلّق", fill = c.surface, textColor = c.onSurface)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("طلبات التوثيق", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), color = c.onSurface)
            TextButton(onClick = onRefreshRequests, enabled = enabled) { Text("تحديث") }
        }
        if (requests.isEmpty()) {
            Text("مفيش طلبات توثيق معلّقة حاليًا.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        } else {
            requests.forEach { request ->
                val user = users.firstOrNull { it.userId == request.userId }
                val handle = request.handle ?: user?.handle
                val displayName = request.displayName ?: user?.displayName ?: "حساب CodeFlash"
                Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (handle != null) "@${handle} · ${displayName}" else displayName, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                        Text("نوع التوثيق: ${request.requestedRole.uppercase()}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        request.evidence.forEach { link ->
                            Text(link, style = MaterialTheme.typography.bodySmall, color = c.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = enabled, onClick = { onReview(request.id, true) }) { Text("قبول التوثيق") }
                            OutlinedButton(enabled = enabled, onClick = { onReview(request.id, false) }) { Text("رفض") }
                        }
                    }
                }
            }
        }
        if (claims.isNotEmpty()) {
            androidx.compose.material3.HorizontalDivider()
            Text("مطالبات ملكية المشاريع", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
            claims.forEach { claim ->
                Surface(shape = RoundedCornerShape(16.dp), color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("المشروع: ${claim.projectId}", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                        Text("الحالة: ${claim.status}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        claim.evidence.forEach { evidence ->
                            Text(evidence, style = MaterialTheme.typography.bodySmall, color = c.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (claim.status == "pending") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = enabled, onClick = { onReviewClaim(claim.id, true) }) { Text("قبول الملكية") }
                                OutlinedButton(enabled = enabled, onClick = { onReviewClaim(claim.id, false) }) { Text("رفض المطالبة") }
                            }
                        }
                    }
                }
            }
        }
        androidx.compose.material3.HorizontalDivider()
        Text("إدارة مميزات حساب", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; selected = null; searchedUsers = false },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("ابحث باسم المستخدم") },
            placeholder = { Text("@username") },
            singleLine = true,
            enabled = enabled,
        )
        if (query.isNotBlank() && selected == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    enabled = !searchingUsers,
                    onClick = {
                        scope.launch {
                            searchingUsers = true
                            searchedUsers = true
                            searchResults = runCatching { onSearchUsers(query.removePrefix("@").trim()) }.getOrDefault(emptyList())
                            searchingUsers = false
                        }
                    },
                ) { Text(if (searchingUsers) "جارٍ البحث..." else "بحث عن المستخدم") }
                Text("اكتب اسم المستخدم أو جزءًا منه", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
            }
            val matches = if (searchedUsers) searchResults else users.filter {
                it.handle.contains(query.removePrefix("@"), ignoreCase = true) ||
                    it.displayName.contains(query, ignoreCase = true)
            }.take(8)
            if (searchedUsers && matches.isEmpty()) {
                Text("مفيش حساب مطابق لاسم المستخدم ده.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            } else {
                matches.take(8).forEach { user ->
                    Surface(
                        onClick = { selected = user; query = "@${user.handle}" },
                        shape = RoundedCornerShape(14.dp),
                        color = c.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(user.displayName, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                                Text("@${user.handle}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                            }
                            if (user.verified) Chip("موثق")
                        }
                    }
                }
            }
        }
        selected?.let { user ->
            Surface(shape = RoundedCornerShape(18.dp), color = c.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("الحساب المحدد", style = MaterialTheme.typography.labelMedium, color = c.onSecondaryContainer)
                    Text(user.displayName, style = MaterialTheme.typography.titleMedium, color = c.onSecondaryContainer)
                    Text("@${user.handle}", style = MaterialTheme.typography.bodyMedium, color = c.onSecondaryContainer)
                    Text(if (user.verified) "شارة الناشر ظاهرة كموثقة" else "الخادم يتحقق من حالة طلب Verified+ قبل أي منح", style = MaterialTheme.typography.bodySmall, color = c.onSecondaryContainer)
                }
            }
            Text("اختار الميزة المطلوب منحها", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
            options.forEach { (key, title, description) ->
                val chosen = feature == key
                Surface(
                    onClick = { feature = key },
                    shape = RoundedCornerShape(16.dp),
                    color = if (chosen) c.primaryContainer else c.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, color = if (chosen) c.onPrimaryContainer else c.onSurface)
                            Text(description, style = MaterialTheme.typography.bodySmall, color = if (chosen) c.onPrimaryContainer else c.onSurfaceVariant)
                            Text(key, style = MaterialTheme.typography.labelSmall, color = if (chosen) c.onPrimaryContainer else c.onSurfaceVariant)
                        }
                        Text(if (chosen) "✓" else "○", style = MaterialTheme.typography.titleLarge, color = if (chosen) c.primary else c.onSurfaceVariant)
                    }
                }
            }
            OutlinedTextField(
                value = expiry,
                onValueChange = { expiry = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("تاريخ انتهاء الصلاحية ISO-8601 (اختياري)") },
                placeholder = { Text("فارغ = بدون انتهاء") },
                singleLine = true,
                enabled = enabled,
            )
            Button(
                onClick = { onGrant(user.userId, feature, expiry.trim().takeIf { it.isNotBlank() }) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("منح الميزة المحددة") }
            androidx.compose.material3.HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("صلاحيات الحساب الحالية", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), color = c.onSurface)
                TextButton(onClick = { scope.launch { loadingGrants = true; entitlements = onLoadEntitlements(user.userId); loadingGrants = false } }, enabled = enabled) { Text("تحديث") }
            }
            if (loadingGrants) LinearProgressIndicator(Modifier.fillMaxWidth())
            val active = entitlements.filter { it.revokedAt == null }
            if (active.isEmpty() && !loadingGrants) {
                Text("لا توجد مميزات مفعّلة لهذا الحساب.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            active.forEach { grant ->
                val label = options.firstOrNull { it.first == grant.featureKey }?.second ?: grant.featureKey
                Surface(shape = RoundedCornerShape(14.dp), color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                            Text(if (grant.expiresAt == null) "دائمة" else "تنتهي: ${grant.expiresAt.take(10)}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                        TextButton(enabled = enabled && grant.id.isNotBlank(), onClick = { onRevoke(grant.id) }) { Text("سحب") }
                    }
                }
            }
        }
        Text("ملاحظة: الموافقة على التوثيق لا تمنح أي ميزة تلقائيًا. كل ميزة تُمنح أو تُسحب بشكل مستقل، والخادم يعيد التحقق من صلاحيات المشرف وحالة التوثيق.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
    }
}

private enum class ModerationTab { Queue, Reports, Learn, History, Verify, Requests, Payments, Features, Updates, Plugins, Users, Items, Announcements, VerifiedPlus, Log }

/**
 * The three figures a moderator opens this screen for: how much is waiting, how long the oldest has waited,
 * and how many reports are open. The first two are what decide whether to start now.
 */
@Composable
private fun QueueStats(waiting: Int, oldest: String?, reports: Int, onWaiting: () -> Unit, onReports: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatTile(waiting.toString(), stringResource(Res.string.mod_stat_waiting), if (waiting > 0) c.primaryContainer else c.surfaceContainerLow, if (waiting > 0) c.onPrimaryContainer else c.onSurface, Modifier.weight(1f), onWaiting)
        StatTile(oldest ?: "—", stringResource(Res.string.mod_stat_oldest), c.surfaceContainerLow, c.onSurface, Modifier.weight(1f), onWaiting)
        StatTile(reports.toString(), stringResource(Res.string.mod_stat_reports), if (reports > 0) c.errorContainer else c.surfaceContainerLow, if (reports > 0) c.onErrorContainer else c.onSurface, Modifier.weight(1f), onReports)
    }
}

@Composable
private fun StatTile(value: String, label: String, fill: Color, content: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = fill, contentColor = content, modifier = modifier) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, color = content.copy(alpha = 0.75f), maxLines = 1)
        }
    }
}

@Composable
private fun ModerationTabs(
    selected: ModerationTab,
    waiting: Int,
    reports: Int,
    learnReports: Int,
    requests: Int,
    payments: Int,
    verifiedPlusRequests: Int,
    onSelect: (ModerationTab) -> Unit,
) {
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsKeyed(ModerationTab.entries, key = { it.name }) { t ->
            // The count is in the label rather than on a badge: a moderator opening this wants to know
            // whether there is anything to do before deciding which tab to be on.
            val count = when (t) {
                ModerationTab.Queue -> waiting
                ModerationTab.Reports -> reports
                ModerationTab.Learn -> learnReports
                ModerationTab.Requests -> requests
                ModerationTab.Payments -> payments
                ModerationTab.VerifiedPlus -> verifiedPlusRequests
                else -> 0
            }
            val label = when (t) {
                ModerationTab.Queue -> stringResource(Res.string.moderation_tab_queue)
                ModerationTab.Reports -> stringResource(Res.string.moderation_tab_reports)
                ModerationTab.Learn -> stringResource(Res.string.learn_reports_title)
                ModerationTab.History -> stringResource(Res.string.moderation_tab_history)
                ModerationTab.Verify -> stringResource(Res.string.moderation_tab_verify)
                ModerationTab.Requests -> stringResource(Res.string.moderation_tab_requests)
                ModerationTab.Payments -> stringResource(Res.string.moderation_tab_payments)
                ModerationTab.Features -> stringResource(Res.string.moderation_tab_features)
                ModerationTab.Updates -> stringResource(Res.string.moderation_tab_updates)
                ModerationTab.Plugins -> stringResource(Res.string.moderation_tab_plugins)
                ModerationTab.Users -> stringResource(Res.string.ctl_tab_users)
                ModerationTab.Items -> stringResource(Res.string.ctl_tab_items)
                ModerationTab.Announcements -> stringResource(Res.string.ann_tab)
                ModerationTab.VerifiedPlus -> "Verified+"
                ModerationTab.Log -> stringResource(Res.string.ctl_tab_log)
            }
            PillChip(
                label = if (count > 0) "$label ($count)" else label,
                selected = t == selected,
                onClick = { onSelect(t) },
                height = 38.dp,
            )
        }
    }
}

/** What is waiting, oldest first, one compact row each. The row opens the review page. */
@Composable
private fun QueueList(
    backend: IdeBackend,
    queue: UiModerationQueue,
    now: Long,
    onOpen: (UiPendingSubmission) -> Unit,
    onReload: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    queue.error?.let { reason ->
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(reason, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            OutlinedButton(onReload) { Text(stringResource(Res.string.retry)) }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) { distinctKeys {
        if (queue.pending.isEmpty() && !queue.loading) {
            item("clear") { EmptyState(stringResource(Res.string.moderation_queue_clear)) }
        }
        // Priority review (premium benefit): verified publishers' submissions first, stable
        // within each group so the oldest still wins. Server ordering mirrors this via
        // cf_review_priority() once store_review_queue adopts it (migration 019).
        itemsKeyed(
            queue.pending.sortedByDescending { it.submitter?.verified == true },
            key = { it.versionId },
        ) { submission ->
            QueueRow(backend, submission, now) { onOpen(submission) }
        }
    } }
}

@Composable
private fun QueueRow(backend: IdeBackend, submission: UiPendingSubmission, now: Long, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val preview = remember(backend, submission.versionId) { submissionPreviewBackend(backend, submission) }
    val item = remember(submission.versionId) { submission.asStoreItem() }
    val flags = remember(submission.versionId) { flagCount(submission) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val icon = rememberItemIcon(preview, item)
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(c.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) icon(Modifier.size(52.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "v${submission.version} · ${submission.submitter?.label ?: "unknown"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // FlowRow, not Row: a banned, flagged update with listing changes carries more chips than fit.
                FlowRow(
                    Modifier.padding(top = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (submission.isNewListing) {
                        Chip(stringResource(Res.string.mod_row_new), fill = c.tertiaryContainer, textColor = c.onTertiaryContainer)
                    } else {
                        Chip(stringResource(Res.string.mod_row_update))
                    }
                    if (submission.edits.isNotEmpty()) Chip(stringResource(Res.string.mod_row_edits))
                    if (submission.submitter?.verified == true) {
                        Chip(
                            stringResource(Res.string.premium_benefit_priority_review_title),
                            fill = c.primaryContainer, textColor = c.onPrimaryContainer,
                        )
                    }
                    if (submission.submitter?.banned == true) {
                        Chip(stringResource(Res.string.moderation_flag_banned), fill = c.errorContainer, textColor = c.onErrorContainer)
                    } else if (flags > 0) {
                        Chip(stringResource(Res.string.mod_row_flags, flags), fill = c.errorContainer, textColor = c.onErrorContainer)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(waitedLabel(submission.submittedAtMs, now), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                Symbol(CaSymbols.chevronRight, contentDescription = null, size = 20.dp, tint = c.onSurfaceVariant)
            }
        }
    }
}

/** The last few decisions, read-only. */
@Composable
private fun HistoryList(recent: List<UiPendingSubmission>) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp)) { distinctKeys {
        if (recent.isEmpty()) item("none") { EmptyState(stringResource(Res.string.moderation_queue_clear)) }
        itemsKeyed(recent, key = { "done:" + it.versionId }) { DecidedRow(it) }
    } }
}

@Composable
private fun EmptyState(text: String) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Symbol(CaSymbols.checkCircle, contentDescription = null, size = 34.dp, tint = c.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
    }
}

/**
 * What someone who is not a moderator sees.
 *
 * Said plainly and once, rather than as four panels each reporting their own 403. Nothing here hints at
 * what is in the queue, because the person reading it is not entitled to know.
 */
@Composable
private fun NotAModerator() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Symbol(
            CaSymbols.gavel,
            contentDescription = null,
            size = 32.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(Res.string.moderation_not_allowed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A decision already taken. Read-only: the queue is where anything is acted on. */
@Composable
private fun DecidedRow(submission: UiPendingSubmission) {
    val c = MaterialTheme.colorScheme
    val approved = submission.status == "approved"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Symbol(
            if (approved) CaSymbols.checkCircle else CaSymbols.block,
            contentDescription = null,
            size = 18.dp,
            tint = if (approved) c.primary else c.error,
        )
        Column(Modifier.weight(1f)) {
            Text(
                "${submission.listing.title} ${submission.version}",
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            submission.reviewNote?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

@Composable
private fun ReportList(
    reports: List<UiReportedContent>,
    enabled: Boolean,
    onOpenItem: (String) -> Unit,
    onHide: (UiReportedContent, Boolean) -> Unit,
    onResolve: (UiReportedContent, Boolean) -> Unit,
    onOpenPublisher: ((String) -> Unit)? = null,
    onBan: (UiReportedContent, Boolean) -> Unit = { _, _ -> },
) {
    val c = MaterialTheme.colorScheme
    if (reports.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Symbol(CaSymbols.checkCircle, contentDescription = null, size = 34.dp, tint = c.primary)
            Text(
                stringResource(Res.string.moderation_reports_none),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        itemsKeyed(reports, key = { it.reportId }) { report ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (report.isPublisherReport) {
                                    report.publisherName ?: report.publisherHandle.orEmpty()
                                } else {
                                    report.itemTitle ?: report.itemSlug.orEmpty()
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = c.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (report.isPublisherReport) {
                                    stringResource(Res.string.moderation_report_publisher)
                                } else if (report.isItemReport) {
                                    stringResource(Res.string.moderation_report_project)
                                } else {
                                    stringResource(Res.string.moderation_report_review)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                            )
                        }
                        Chip(report.reason, fill = c.errorContainer, textColor = c.onErrorContainer)
                    }
                    if (report.reviewHidden) {
                        Spacer(Modifier.height(6.dp))
                        Chip(stringResource(Res.string.moderation_already_hidden))
                    }
                    // Where the project stands, and how many people flagged it: a held or archived one has
                    // already left the listings, and three reports read differently from one.
                    val stateLabel = when (report.itemState) {
                        UiListingState.ARCHIVED -> stringResource(Res.string.moderation_item_archived)
                        UiListingState.HELD_FOR_REPORTS -> stringResource(Res.string.moderation_item_held)
                        UiListingState.REMOVED -> stringResource(Res.string.moderation_item_removed)
                        else -> null
                    }
                    if (stateLabel != null || (report.isItemReport && report.itemOpenReports > 1) || report.publisherBanned) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            stateLabel?.let { Chip(it) }
                            if (report.isItemReport && report.itemOpenReports > 1) {
                                Chip(pluralStringResource(Res.plurals.mod_open_reports, report.itemOpenReports, report.itemOpenReports))
                            }
                            if (report.publisherBanned) Chip(stringResource(Res.string.moderation_flag_banned))
                        }
                    }
                    report.reviewText?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(10.dp))
                        Surface(shape = RoundedCornerShape(12.dp), color = c.surfaceContainerHighest) {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                    report.detail?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(Res.string.moderation_reporter_said, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        report.itemSlug?.let { slug ->
                            TextButton(onClick = { onOpenItem(slug) }) {
                                Text(stringResource(Res.string.moderation_open_listing))
                            }
                        }
                        // A publisher report: their page (none while banned), and the ban itself.
                        val handle = report.publisherHandle
                        if (report.isPublisherReport && handle != null) {
                            if (!report.publisherBanned && onOpenPublisher != null) {
                                TextButton(onClick = { onOpenPublisher(handle) }) {
                                    Text(stringResource(Res.string.moderation_view_publisher))
                                }
                            }
                            TextButton(onClick = { onBan(report, !report.publisherBanned) }, enabled = enabled) {
                                val name = report.publisherName ?: handle
                                Text(
                                    stringResource(if (report.publisherBanned) Res.string.mod_unban else Res.string.mod_ban, name),
                                    color = if (report.publisherBanned) Color.Unspecified else c.error,
                                )
                            }
                        }
                        // Only for a review report: an item report has no review to hide, and the action
                        // for one is banning the publisher, which is not this screen.
                        if (!report.isItemReport && report.reviewAuthorId != null) {
                            TextButton(
                                onClick = { onHide(report, !report.reviewHidden) },
                                enabled = enabled,
                            ) {
                                Text(
                                    if (report.reviewHidden) {
                                        stringResource(Res.string.moderation_restore_review)
                                    } else {
                                        stringResource(Res.string.moderation_hide_review)
                                    },
                                )
                            }
                        }
                        TextButton(onClick = { onResolve(report, false) }, enabled = enabled) {
                            Text(stringResource(Res.string.moderation_dismiss_report))
                        }
                        TextButton(onClick = { onResolve(report, true) }, enabled = enabled) {
                            Text(stringResource(Res.string.moderation_mark_actioned))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reported Learn content: one card per reported question, answer or solution, with how many reports it has
 * and why. Three open reports hide an item automatically, so "Keep" is also how an auto-hide is undone.
 */
@Composable
private fun LearnReportList(
    reports: List<dev.ide.ui.backend.UiLearnReport>,
    enabled: Boolean,
    onResolve: (dev.ide.ui.backend.UiLearnReport, hide: Boolean) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) { distinctKeys {
        if (reports.isEmpty()) {
            item("clear") {
                Text(stringResource(Res.string.moderation_reports_none), color = c.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
            }
        }
        itemsKeyed(reports.size, key = { reports[it].id }) { i ->
            val r = reports[i]
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        listOfNotNull(r.kind, r.reason, stringResource(Res.string.learn_reports_n, r.reports),
                            if (r.hidden) stringResource(Res.string.learn_hidden_label) else null).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = c.primary,
                    )
                    Text(r.excerpt, style = MaterialTheme.typography.bodyMedium, maxLines = 6)
                    r.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                    Text(
                        listOfNotNull(r.lessonTitle, r.authorHandle?.let { "@$it" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = c.outline,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onResolve(r, true) }, enabled = enabled) { Text(stringResource(Res.string.learn_hide)) }
                        TextButton(onClick = { onResolve(r, false) }, enabled = enabled) { Text(stringResource(Res.string.learn_keep)) }
                    }
                }
            }
        }
    } }
}

/** The publishers in the store, with a Verify button that asks for how long. */
@Composable
private fun VerifyList(
    backend: IdeBackend,
    page: UiPublisherPage,
    enabled: Boolean,
    onSet: (UiManagedPublisher, String, Int?) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var choosing by remember { mutableStateOf<UiManagedPublisher?>(null) }
    val failure = page.error
    if (failure != null) {
        Text(
            failure,
            style = MaterialTheme.typography.bodyMedium,
            color = c.error,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        )
        return
    }
    if (page.publishers.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Symbol(CaSymbols.checkCircle, contentDescription = null, size = 34.dp, tint = c.onSurfaceVariant)
            Text(
                stringResource(Res.string.verify_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        itemsKeyed(page.publishers, key = { it.userId }) { publisher ->
            val name = publisher.displayName.ifBlank { publisher.handle }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ProfileAvatar(backend = backend, name = name, avatarUrl = publisher.avatarUrl, size = 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            name,
                            style = MaterialTheme.typography.titleSmall,
                            color = c.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "@${publisher.handle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        VerifyStatus(publisher)
                    }
                    OutlinedButton(onClick = { choosing = publisher }, enabled = enabled) {
                        Text(
                            stringResource(
                                if (publisher.verified) Res.string.verify_change else Res.string.verify_button,
                            ),
                        )
                    }
                }
            }
        }
    }

    choosing?.let { target ->
        VerifyDialog(
            publisher = target,
            onDismiss = { choosing = null },
            onPick = { mode, days ->
                choosing = null
                onSet(target, mode, days)
            },
        )
    }
}

/** Verified forever, verified until a date, or not verified. */
@Composable
private fun VerifyStatus(publisher: UiManagedPublisher) {
    val c = MaterialTheme.colorScheme
    val until = publisher.verifiedUntil
    val label = when {
        !publisher.verified -> stringResource(Res.string.verify_none)
        until == null -> stringResource(Res.string.verify_forever)
        else -> stringResource(Res.string.verify_until, until.take(10))
    }
    Chip(
        label,
        fill = if (publisher.verified) c.primaryContainer else c.surfaceContainerHigh,
        textColor = if (publisher.verified) c.onPrimaryContainer else c.onSurfaceVariant,
    )
}

/**
 * How long to verify for. Presets cover the usual cases; the field covers the rest, between 1 and 3650 days,
 * which is the same range the backend accepts.
 */
@Composable
private fun VerifyDialog(
    publisher: UiManagedPublisher,
    onDismiss: () -> Unit,
    onPick: (String, Int?) -> Unit,
) {
    var custom by remember { mutableStateOf("") }
    val customDays = custom.toIntOrNull()?.takeIf { it in 1..3650 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    Res.string.verify_dialog_title,
                    publisher.displayName.ifBlank { publisher.handle },
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onPick("days", 30) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.verify_one_month))
                }
                OutlinedButton(onClick = { onPick("days", 60) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.verify_two_months))
                }
                OutlinedButton(onClick = { onPick("forever", null) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.verify_forever_button))
                }
                if (publisher.verified) {
                    TextButton(onClick = { onPick("off", null) }) {
                        Text(stringResource(Res.string.verify_remove))
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = { typed -> custom = typed.filter { it.isDigit() }.take(4) },
                    label = { Text(stringResource(Res.string.verify_custom_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { customDays?.let { onPick("days", it) } },
                enabled = customDays != null,
            ) { Text(stringResource(Res.string.verify_custom_button)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.verify_cancel)) }
        },
    )
}

/** Case-insensitive match of [query] against any of [fields]. A blank query matches everything. */
private fun matches(query: String, vararg fields: String): Boolean {
    val q = query.trim()
    return q.isEmpty() || fields.any { it.contains(q, ignoreCase = true) }
}

/** The control panel's search box, shared by the Users and Items tabs. Filters what is already loaded. */
@Composable
private fun ControlSearch(query: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        label = { Text(stringResource(Res.string.ctl_search)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

/** A yes/no question before a change that is hard to see the effect of. Used for bans and admin access. */
@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ctl_cancel)) } },
    )
}

/**
 * Publisher accounts, with ban and admin access. Verification is set from the Verify tab, which already
 * has the duration choices, so this list does not repeat them.
 */
@Composable
private fun UsersList(
    users: List<UiAdminUser>,
    enabled: Boolean,
    onBan: (UiAdminUser, Boolean) -> Unit,
    onAdmin: (UiAdminUser, Boolean) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var banTarget by remember { mutableStateOf<UiAdminUser?>(null) }
    var adminTarget by remember { mutableStateOf<UiAdminUser?>(null) }
    val shown = users.filter { matches(query, it.handle, it.displayName) }

    ControlSearch(query) { query = it }
    if (shown.isEmpty()) {
        ControlEmpty(stringResource(Res.string.ctl_users_empty))
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            itemsKeyed(shown, key = { it.userId }) { user ->
                val name = user.displayName.ifBlank { user.handle }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = c.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            name,
                            style = MaterialTheme.typography.titleSmall,
                            color = c.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "@${user.handle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (user.verified) Chip(stringResource(Res.string.ctl_badge_verified), fill = c.primaryContainer, textColor = c.onPrimaryContainer)
                            if (user.isAdmin) Chip(stringResource(Res.string.ctl_badge_admin), fill = c.secondaryContainer, textColor = c.onSecondaryContainer)
                            if (user.banned) Chip(stringResource(Res.string.ctl_badge_banned), fill = c.errorContainer, textColor = c.onErrorContainer)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { banTarget = user }, enabled = enabled) {
                                Text(stringResource(if (user.banned) Res.string.ctl_unban else Res.string.ctl_ban))
                            }
                            OutlinedButton(onClick = { adminTarget = user }, enabled = enabled) {
                                Text(stringResource(if (user.isAdmin) Res.string.ctl_remove_admin else Res.string.ctl_make_admin))
                            }
                        }
                    }
                }
            }
        }
    }

    banTarget?.let { target ->
        val label = target.displayName.ifBlank { target.handle }
        ConfirmDialog(
            title = stringResource(if (target.banned) Res.string.ctl_unban_title else Res.string.ctl_ban_title, label),
            body = stringResource(if (target.banned) Res.string.ctl_unban_body else Res.string.ctl_ban_body),
            confirm = stringResource(if (target.banned) Res.string.ctl_unban else Res.string.ctl_ban),
            onConfirm = {
                banTarget = null
                onBan(target, !target.banned)
            },
            onDismiss = { banTarget = null },
        )
    }
    adminTarget?.let { target ->
        val label = target.displayName.ifBlank { target.handle }
        ConfirmDialog(
            title = stringResource(if (target.isAdmin) Res.string.ctl_remove_admin_title else Res.string.ctl_make_admin_title, label),
            body = stringResource(if (target.isAdmin) Res.string.ctl_remove_admin_body else Res.string.ctl_make_admin_body),
            confirm = stringResource(if (target.isAdmin) Res.string.ctl_remove_admin else Res.string.ctl_make_admin),
            onConfirm = {
                adminTarget = null
                onAdmin(target, !target.isAdmin)
            },
            onDismiss = { adminTarget = null },
        )
    }
}

/** Store items with their status, and the buttons that move them between statuses. Delete asks first. */
@Composable
private fun ItemsList(
    items: List<UiAdminStoreItem>,
    enabled: Boolean,
    onStatus: (UiAdminStoreItem, String) -> Unit,
    onDelete: (UiAdminStoreItem) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<UiAdminStoreItem?>(null) }
    val shown = items.filter { matches(query, it.title, it.slug, it.publisher) }

    ControlSearch(query) { query = it }
    if (shown.isEmpty()) {
        ControlEmpty(stringResource(Res.string.ctl_items_empty))
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            itemsKeyed(shown, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = c.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            item.title.ifBlank { item.slug },
                            style = MaterialTheme.typography.titleSmall,
                            color = c.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(Res.string.ctl_item_meta, item.slug, item.publisher.ifBlank { "—" }, item.installs),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Chip(itemStatusLabel(item.status), fill = c.surfaceContainerHigh, textColor = c.onSurfaceVariant)
                            if (item.featured) Chip(stringResource(Res.string.ctl_badge_featured), fill = c.primaryContainer, textColor = c.onPrimaryContainer)
                        }
                        // Only the moves that make sense from the current status are offered.
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (item.status != "approved") {
                                OutlinedButton(onClick = { onStatus(item, "approved") }, enabled = enabled) {
                                    Text(stringResource(Res.string.ctl_item_approve))
                                }
                            }
                            if (item.status == "approved") {
                                OutlinedButton(onClick = { onStatus(item, "unpublished") }, enabled = enabled) {
                                    Text(stringResource(Res.string.ctl_item_unpublish))
                                }
                            }
                            if (item.status != "rejected") {
                                OutlinedButton(onClick = { onStatus(item, "rejected") }, enabled = enabled) {
                                    Text(stringResource(Res.string.ctl_item_reject))
                                }
                            }
                            TextButton(onClick = { deleting = item }, enabled = enabled) {
                                Text(stringResource(Res.string.ctl_item_delete))
                            }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { target ->
        ConfirmDialog(
            title = stringResource(Res.string.ctl_item_delete_title, target.title.ifBlank { target.slug }),
            body = stringResource(Res.string.ctl_item_delete_body),
            confirm = stringResource(Res.string.ctl_item_delete),
            onConfirm = {
                deleting = null
                onDelete(target)
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun itemStatusLabel(status: String): String = when (status) {
    "approved" -> stringResource(Res.string.ctl_status_approved)
    "unpublished" -> stringResource(Res.string.ctl_status_unpublished)
    "rejected" -> stringResource(Res.string.ctl_status_rejected)
    else -> stringResource(Res.string.ctl_status_pending)
}

/** The admin action log, newest first. Unknown action names are shown as they were written. */
@Composable
private fun LogList(entries: List<UiAdminLogEntry>) {
    val c = MaterialTheme.colorScheme
    if (entries.isEmpty()) {
        ControlEmpty(stringResource(Res.string.ctl_log_empty))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        itemsKeyed(entries, key = { it.id }) { entry ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    logActionLabel(entry.action),
                    style = MaterialTheme.typography.titleSmall,
                    color = c.onSurface,
                )
                Text(
                    stringResource(Res.string.ctl_log_meta, entry.actor.ifBlank { "—" }, entry.at.take(16).replace('T', ' ')),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                )
                if (entry.target.isNotBlank()) {
                    Text(
                        entry.target,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun logActionLabel(action: String): String = when (action) {
    "ban" -> stringResource(Res.string.ctl_log_ban)
    "unban" -> stringResource(Res.string.ctl_log_unban)
    "admin_grant" -> stringResource(Res.string.ctl_log_admin_grant)
    "admin_revoke" -> stringResource(Res.string.ctl_log_admin_revoke)
    "item_approved" -> stringResource(Res.string.ctl_log_item_approved)
    "item_unpublished" -> stringResource(Res.string.ctl_log_item_unpublished)
    "item_rejected" -> stringResource(Res.string.ctl_log_item_rejected)
    "item_delete" -> stringResource(Res.string.ctl_log_item_delete)
    "announcement_send" -> stringResource(Res.string.ctl_log_announcement_send)
    "announcement_on" -> stringResource(Res.string.ctl_log_announcement_on)
    "announcement_off" -> stringResource(Res.string.ctl_log_announcement_off)
    else -> action
}

/** What a moderator typed for a new notice. The handle is only read when the audience is one publisher. */
private data class AnnouncementDraft(
    val title: String,
    val body: String,
    val level: String,
    val audience: String,
    val handle: String,
    val link: String,
)

/**
 * Announcements: compose a notice, see how it will look, and send it to everyone, to verified publishers,
 * or to one publisher. Below it, what was sent, how many people have read each notice, and an on/off switch
 * that stops a notice from reaching anyone without deleting it.
 */
@Composable
private fun AnnouncementsPanel(
    notices: List<UiStoreAnnouncement>,
    enabled: Boolean,
    onSend: (AnnouncementDraft) -> Unit,
    onToggle: (UiStoreAnnouncement) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("info") }
    var audience by remember { mutableStateOf("all") }
    var handle by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }

    val titleOk = title.isNotBlank()
    val messageOk = message.isNotBlank()
    val handleOk = audience != "user" || handle.isNotBlank()
    val linkOk = link.isBlank() || link.trim().startsWith("https://")
    val canSend = enabled && titleOk && messageOk && handleOk && linkOk

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(Res.string.ann_compose),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.onSurface,
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    singleLine = true,
                    label = { Text(stringResource(Res.string.ann_title_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it.take(1000) },
                    minLines = 3,
                    label = { Text(stringResource(Res.string.ann_body_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(stringResource(Res.string.ann_level_label), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillChip(stringResource(Res.string.ann_level_info), selected = level == "info", onClick = { level = "info" }, height = 38.dp)
                    PillChip(stringResource(Res.string.ann_level_warning), selected = level == "warning", onClick = { level = "warning" }, height = 38.dp)
                    PillChip(stringResource(Res.string.ann_level_error), selected = level == "error", onClick = { level = "error" }, height = 38.dp)
                }

                Text(stringResource(Res.string.ann_audience_label), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillChip(stringResource(Res.string.ann_audience_all), selected = audience == "all", onClick = { audience = "all" }, height = 38.dp)
                    PillChip(stringResource(Res.string.ann_audience_verified), selected = audience == "verified", onClick = { audience = "verified" }, height = 38.dp)
                    PillChip(stringResource(Res.string.ann_audience_user), selected = audience == "user", onClick = { audience = "user" }, height = 38.dp)
                }
                if (audience == "user") {
                    OutlinedTextField(
                        value = handle,
                        onValueChange = { handle = it.trim().take(40) },
                        singleLine = true,
                        label = { Text(stringResource(Res.string.ann_handle_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it.take(300) },
                    singleLine = true,
                    isError = !linkOk,
                    label = { Text(stringResource(Res.string.ann_link_label)) },
                    supportingText = { if (!linkOk) Text(stringResource(Res.string.ann_link_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                // What a publisher will see. Drawn from the same fields that are sent, so it cannot drift.
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = c.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(Res.string.ann_preview), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                        Text(
                            title.trim().ifBlank { "—" },
                            style = MaterialTheme.typography.titleSmall,
                            color = c.onSurface,
                        )
                        if (message.isNotBlank()) {
                            Text(message.trim(), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        }
                    }
                }

                Button(
                    onClick = {
                        onSend(
                            AnnouncementDraft(
                                title = title.trim(),
                                body = message.trim(),
                                level = level,
                                audience = audience,
                                handle = handle.trim(),
                                link = link.trim(),
                            ),
                        )
                        // Cleared on send. The notice list reloads either way, and a refusal shows above it.
                        title = ""
                        message = ""
                        link = ""
                    },
                    enabled = canSend,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(Res.string.ann_send)) }

                Text(
                    stringResource(Res.string.ann_history),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.onSurface,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        if (notices.isEmpty()) {
            item { ControlEmpty(stringResource(Res.string.ann_empty)) }
        } else {
            itemsKeyed(notices, key = { it.id }) { notice ->
                AnnouncementCard(notice, enabled, onToggle)
            }
        }
    }
}

/** One sent notice: what it said, who got it, how many read it, and the switch to turn it off. */
@Composable
private fun AnnouncementCard(notice: UiStoreAnnouncement, enabled: Boolean, onToggle: (UiStoreAnnouncement) -> Unit) {
    val c = MaterialTheme.colorScheme
    val audienceLabel = when (notice.audience) {
        "verified" -> stringResource(Res.string.ann_audience_verified)
        "user" -> stringResource(Res.string.ann_audience_user_named, notice.target)
        else -> stringResource(Res.string.ann_audience_all)
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                notice.title,
                style = MaterialTheme.typography.titleSmall,
                color = c.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                notice.body,
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(audienceLabel, fill = c.secondaryContainer, textColor = c.onSecondaryContainer)
                Chip(stringResource(Res.string.ann_reads, notice.reads), fill = c.surfaceContainerHighest, textColor = c.onSurface)
                if (notice.active) {
                    Chip(stringResource(Res.string.ann_active), fill = c.primaryContainer, textColor = c.onPrimaryContainer)
                } else {
                    Chip(stringResource(Res.string.ann_paused), fill = c.errorContainer, textColor = c.onErrorContainer)
                }
            }
            Text(
                notice.createdAt.take(16).replace('T', ' '),
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
            )
            OutlinedButton(onClick = { onToggle(notice) }, enabled = enabled) {
                Text(stringResource(if (notice.active) Res.string.ann_pause else Res.string.ann_resume))
            }
        }
    }
}

@Composable
private fun ControlEmpty(text: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The Get plugins list, as an admin edits it: add a plugin, tap one to change or remove it. */
@Composable
private fun PluginsList(
    plugins: List<UiAdminPlugin>,
    enabled: Boolean,
    onSave: (String, String, String, String, String?, String?, String?, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    // Null when no dialog is open; a plugin when editing it; adding is its own flag.
    var editing by remember { mutableStateOf<UiAdminPlugin?>(null) }
    var adding by remember { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "add") {
            OutlinedButton(enabled = enabled, onClick = { adding = true }) {
                Text(stringResource(Res.string.plugin_admin_add))
            }
        }
        if (plugins.isEmpty()) {
            item(key = "empty") {
                Text(stringResource(Res.string.plugin_admin_empty), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        }
        items(plugins, key = { it.id }) { p ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = { editing = p }),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("${p.name} ${p.version}", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(p.id, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
        }
    }

    if (adding || editing != null) {
        val current = editing
        PluginDialog(
            plugin = current,
            onDismiss = { adding = false; editing = null },
            onSave = { id, name, version, url, page, tagline, description, publisher ->
                adding = false
                editing = null
                onSave(id, name, version, url, page, tagline, description, publisher)
            },
            onDelete = { id ->
                adding = false
                editing = null
                onDelete(id)
            },
        )
    }
}

@Composable
private fun PluginDialog(
    plugin: UiAdminPlugin?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String?, String?, String?, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var id by remember { mutableStateOf(plugin?.id.orEmpty()) }
    var name by remember { mutableStateOf(plugin?.name.orEmpty()) }
    var publisher by remember { mutableStateOf("CodeFlash") }
    var version by remember { mutableStateOf(plugin?.version.orEmpty()) }
    var url by remember { mutableStateOf(plugin?.downloadUrl.orEmpty()) }
    var page by remember { mutableStateOf(plugin?.pageUrl.orEmpty()) }
    var tagline by remember { mutableStateOf(plugin?.tagline.orEmpty()) }
    var description by remember { mutableStateOf(plugin?.description.orEmpty()) }
    // The link has to be https: the app opens it in the browser, and the store refuses anything else.
    val ready = id.isNotBlank() && name.isNotBlank() && version.isNotBlank() && url.startsWith("https://")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (plugin == null) Res.string.plugin_admin_add else Res.string.plugin_admin_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = id, onValueChange = { id = it }, singleLine = true, enabled = plugin == null,
                    label = { Text(stringResource(Res.string.plugin_admin_id)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text(stringResource(Res.string.plugin_admin_name)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = publisher, onValueChange = { publisher = it }, singleLine = true,
                    label = { Text(stringResource(Res.string.plugin_admin_publisher)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = version, onValueChange = { version = it }, singleLine = true,
                    label = { Text(stringResource(Res.string.plugin_admin_version)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url, onValueChange = { url = it }, singleLine = true,
                    label = { Text(stringResource(Res.string.plugin_admin_download)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = page, onValueChange = { page = it }, singleLine = true,
                    label = { Text(stringResource(Res.string.plugin_admin_page)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tagline, onValueChange = { tagline = it }, singleLine = true,
                    label = { Text(stringResource(Res.string.plugin_admin_tagline)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description, onValueChange = { description = it }, minLines = 3,
                    label = { Text(stringResource(Res.string.plugin_admin_description)) }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = ready,
                onClick = {
                    onSave(id.trim(), name.trim(), version.trim(), url.trim(), page.trim().ifBlank { null },
                        tagline.trim().ifBlank { null }, description.trim().ifBlank { null }, publisher.trim().ifBlank { "CodeFlash" })
                },
            ) { Text(stringResource(Res.string.plugin_admin_save)) }
        },
        dismissButton = {
            Row {
                if (plugin != null) {
                    TextButton(onClick = { onDelete(plugin.id) }) { Text(stringResource(Res.string.plugin_admin_delete)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.plugin_admin_cancel)) }
            }
        },
    )
}

/**
 * Verification requests from publishers who asked for one. Tap a row for their details, then open their
 * profile, verify them for 30 days, or mark the request done without verifying.
 */
@Composable
private fun RenewalList(
    requests: List<UiRenewalRequest>,
    enabled: Boolean,
    onOpenPublisher: (String) -> Unit,
    onDone: (String) -> Unit,
    onVerify: (UiRenewalRequest) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var open by remember { mutableStateOf<UiRenewalRequest?>(null) }
    if (requests.isEmpty()) {
        Text(
            stringResource(Res.string.requests_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        )
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(requests, key = { it.id }) { r ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().clickable { open = r },
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "${r.displayName.ifBlank { r.handle }}  @${r.handle}",
                        style = MaterialTheme.typography.titleSmall,
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        r.note?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.requests_no_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    open?.let { r ->
        val status = when {
            !r.verified -> stringResource(Res.string.requests_status_unverified)
            r.verifiedUntil == null -> stringResource(Res.string.requests_status_forever)
            else -> stringResource(Res.string.requests_status_verified_until, r.verifiedUntil.orEmpty().take(10))
        }
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(r.displayName.ifBlank { r.handle }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("@${r.handle}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = c.onSurface)
                    Text(
                        stringResource(Res.string.requests_sent_at, r.createdAt.take(10)),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                    Text(
                        r.note?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.requests_no_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurface,
                    )
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = enabled, onClick = { open = null; onVerify(r) }) {
                        Text(stringResource(Res.string.requests_verify_month))
                    }
                    TextButton(enabled = enabled, onClick = { open = null; onDone(r.id) }) {
                        Text(stringResource(Res.string.requests_done))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { open = null; onOpenPublisher(r.handle) }) {
                    Text(stringResource(Res.string.requests_open_profile))
                }
            },
        )
    }
}

/** A plan's name as the buyer sees it. */
@Composable
private fun planName(code: String): String = when (code) {
    "1m" -> stringResource(Res.string.payment_plan_month)
    "2m" -> stringResource(Res.string.payment_plan_two_months)
    else -> stringResource(Res.string.payment_plan_forever)
}

/**
 * The Payments tab: the plans and their offers on top (tap one to change its price or switch it off), then the
 * payments waiting for a decision. Confirming extends the buyer's verification; rejecting asks for a reason they will see.
 */
@Composable
private fun PaymentsList(
    plans: List<UiAdminPlan>,
    payments: List<UiAdminPaymentRequest>,
    enabled: Boolean,
    onConfirm: (String) -> Unit,
    onReject: (String, String?) -> Unit,
    onSavePlan: (String, Int, Int?, Boolean) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf<UiAdminPlan?>(null) }
    var rejecting by remember { mutableStateOf<UiAdminPaymentRequest?>(null) }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "plans-title") {
            Text(
                stringResource(Res.string.payments_plan_prices_title),
                style = MaterialTheme.typography.titleMedium,
                color = c.onSurface,
            )
        }
        items(plans, key = { it.code }) { p ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = { editing = p }),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(planName(p.code), style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                    Spacer(Modifier.height(4.dp))
                    val offer = p.listPriceEgp?.let { " · ${stringResource(Res.string.payment_offer_tag)} ($it)" }.orEmpty()
                    val state = if (p.active) stringResource(Res.string.payments_plan_on) else stringResource(Res.string.payments_plan_off)
                    Text(
                        "${p.priceEgp} ${stringResource(Res.string.payment_currency)}$offer · $state",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "payments-title") {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(Res.string.moderation_tab_payments),
                style = MaterialTheme.typography.titleMedium,
                color = c.onSurface,
            )
        }
        if (payments.isEmpty()) {
            item(key = "payments-empty") {
                Text(
                    stringResource(Res.string.payments_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(payments, key = { it.id }) { r ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "${r.displayName.ifBlank { r.handle }}  @${r.handle}",
                        style = MaterialTheme.typography.titleSmall,
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${planName(r.planCode)} · ${r.amountEgp} ${stringResource(Res.string.payment_currency)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurface,
                    )
                    Text(
                        stringResource(Res.string.payments_ref, r.reference),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                    Text(
                        stringResource(Res.string.requests_sent_at, r.createdAt.take(10)),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row {
                        TextButton(enabled = enabled, onClick = { onConfirm(r.id) }) {
                            Text(stringResource(Res.string.payments_confirm))
                        }
                        TextButton(enabled = enabled, onClick = { rejecting = r }) {
                            Text(stringResource(Res.string.payments_reject))
                        }
                    }
                }
            }
        }
    }

    editing?.let { p ->
        PlanDialog(
            plan = p,
            onDismiss = { editing = null },
            onSave = { price, list, active ->
                editing = null
                onSavePlan(p.code, price, list, active)
            },
        )
    }
    rejecting?.let { r ->
        RejectPaymentDialog(
            request = r,
            onDismiss = { rejecting = null },
            onReject = { note ->
                rejecting = null
                onReject(r.id, note)
            },
        )
    }
}

/** Change one plan's price, or set an offer (a normal price above the offer; leave it empty for no offer), or switch it off. */
@Composable
private fun PlanDialog(
    plan: UiAdminPlan,
    onDismiss: () -> Unit,
    onSave: (Int, Int?, Boolean) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var price by remember(plan.code) { mutableStateOf(plan.priceEgp.toString()) }
    var list by remember(plan.code) { mutableStateOf(plan.listPriceEgp?.toString().orEmpty()) }
    var active by remember(plan.code) { mutableStateOf(plan.active) }
    val priceValue = price.toIntOrNull()?.takeIf { it in 0..100_000 }
    val listValue = list.toIntOrNull()
    val listOk = list.isBlank() || (listValue != null && priceValue != null && listValue > priceValue)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(planName(plan.code)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = price,
                    onValueChange = { price = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text(stringResource(Res.string.payments_price_label)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = list,
                    onValueChange = { list = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text(stringResource(Res.string.payments_list_label)) },
                    singleLine = true,
                )
                TextButton(onClick = { active = !active }) {
                    Text(
                        if (active) stringResource(Res.string.payments_turn_off)
                        else stringResource(Res.string.payments_turn_on),
                    )
                }
                Text(
                    if (active) stringResource(Res.string.payments_plan_on) else stringResource(Res.string.payments_plan_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = priceValue != null && listOk,
                onClick = { priceValue?.let { onSave(it, listValue, active) } },
            ) { Text(stringResource(Res.string.payments_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.payments_cancel)) }
        },
    )
}

/** The note a rejected buyer reads. Optional, but a reason is what tells them what to fix. */
@Composable
private fun RejectPaymentDialog(
    request: UiAdminPaymentRequest,
    onDismiss: () -> Unit,
    onReject: (String?) -> Unit,
) {
    var note by remember(request.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.payments_reject_title)) },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(300) },
                label = { Text(stringResource(Res.string.payments_reject_note_label)) },
                minLines = 2,
            )
        },
        confirmButton = {
            TextButton(onClick = { onReject(note.trim().takeIf { it.isNotEmpty() }) }) {
                Text(stringResource(Res.string.payments_reject))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.payments_cancel)) }
        },
    )
}

private val featureKeyPattern = Regex("[a-z0-9-]{2,40}")

@Composable
private fun featureSummary(f: UiAdminFeature): String {
    val state = if (f.enabled) stringResource(Res.string.rollout_on) else stringResource(Res.string.rollout_off)
    val who = audienceLabel(f.audience)
    return "$state · ${f.percent}% · $who"
}

@Composable
private fun audienceLabel(audience: String): String =
    when (audience) {
        "verified" -> stringResource(Res.string.rollout_audience_verified)
        "admin" -> stringResource(Res.string.rollout_audience_admin)
        else -> stringResource(Res.string.rollout_audience_all)
    }

/** Features with their rollout. Tap one to change it, or add a new one with its key. */
@Composable
private fun FeaturesList(
    features: List<UiAdminFeature>,
    enabled: Boolean,
    onSave: (String, Boolean, Int, String, List<String>) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf<UiAdminFeature?>(null) }
    var creating by remember { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "add") {
            OutlinedButton(enabled = enabled, onClick = { creating = true }) {
                Text(stringResource(Res.string.rollout_add_feature))
            }
        }
        if (features.isEmpty()) {
            item(key = "empty") {
                Text(stringResource(Res.string.rollout_empty), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        }
        items(features, key = { it.key }) { f ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = { editing = f }),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(f.key, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(featureSummary(f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
        }
    }

    if (creating) {
        FeatureDialog(
            feature = null,
            onDismiss = { creating = false },
            onSave = { key, on, percent, audience, ids ->
                creating = false
                onSave(key, on, percent, audience, ids)
            },
        )
    }
    editing?.let { f ->
        FeatureDialog(
            feature = f,
            onDismiss = { editing = null },
            onSave = { key, on, percent, audience, ids ->
                editing = null
                onSave(key, on, percent, audience, ids)
            },
        )
    }
}

@Composable
private fun FeatureDialog(
    feature: UiAdminFeature?,
    onDismiss: () -> Unit,
    onSave: (String, Boolean, Int, String, List<String>) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var key by remember(feature?.key) { mutableStateOf(feature?.key.orEmpty()) }
    var on by remember(feature?.key) { mutableStateOf(feature?.enabled ?: true) }
    var percent by remember(feature?.key) { mutableStateOf((feature?.percent ?: 100).toString()) }
    var audience by remember(feature?.key) { mutableStateOf(feature?.audience ?: "all") }
    val percentValue = percent.toIntOrNull()?.takeIf { it in 0..100 }
    val keyOk = feature != null || featureKeyPattern.matches(key)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(feature?.key ?: stringResource(Res.string.rollout_add_feature)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (feature == null) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { raw ->
                            key = raw.lowercase().filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '-' }.take(40)
                        },
                        label = { Text(stringResource(Res.string.rollout_key_label)) },
                        singleLine = true,
                    )
                    if (key.isNotEmpty() && !keyOk) {
                        Text(
                            stringResource(Res.string.rollout_key_invalid),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.error,
                        )
                    }
                }
                OutlinedTextField(
                    value = percent,
                    onValueChange = { percent = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text(stringResource(Res.string.rollout_percent_label)) },
                    singleLine = true,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(1, 5, 25, 50, 100).forEach { preset ->
                        TextButton(onClick = { percent = preset.toString() }) { Text("$preset%") }
                    }
                }
                TextButton(onClick = { on = !on }) {
                    Text(if (on) stringResource(Res.string.rollout_turn_off) else stringResource(Res.string.rollout_turn_on))
                }
                TextButton(onClick = { audience = if (audience == "all") "verified" else "all" }) {
                    Text(audienceLabel(audience))
                }
                if (feature != null) {
                    Text(
                        stringResource(Res.string.rollout_allowlist, feature.allowUserIds.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = keyOk && percentValue != null,
                onClick = {
                    val p = percentValue ?: return@TextButton
                    onSave(feature?.key ?: key, on, p, audience, feature?.allowUserIds.orEmpty())
                },
            ) { Text(stringResource(Res.string.rollout_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.rollout_cancel)) }
        },
    )
}

/** Builds you publish for the in-app update, with their channel, rollout and audience. */
@Composable
private fun ReleasesList(
    releases: List<UiAdminRelease>,
    enabled: Boolean,
    onPublish: (Int, String, String, String, String?, Int, String, Boolean) -> Unit,
    onEdit: (String, Boolean, Int, String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var publishing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<UiAdminRelease?>(null) }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "publish") {
            OutlinedButton(enabled = enabled, onClick = { publishing = true }) {
                Text(stringResource(Res.string.release_publish))
            }
        }
        if (releases.isEmpty()) {
            item(key = "empty") {
                Text(stringResource(Res.string.release_empty), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        }
        items(releases, key = { it.id }) { r ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = { editing = r }),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(Res.string.release_card, r.versionName, r.versionCode),
                        style = MaterialTheme.typography.titleSmall,
                        color = c.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    val state = if (r.enabled) stringResource(Res.string.rollout_on) else stringResource(Res.string.rollout_off)
                    val required = if (r.mandatory) " · " + stringResource(Res.string.release_required_badge) else ""
                    Text(
                        "${channelLabel(r.channel)} · $state · ${r.percent}% · ${audienceLabel(r.audience)}$required",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (publishing) {
        ReleaseDialog(
            release = null,
            onDismiss = { publishing = false },
            onPublish = { code, name, channel, url, notes, percent, audience, mandatory ->
                publishing = false
                onPublish(code, name, channel, url, notes, percent, audience, mandatory)
            },
            onEdit = { _, _, _, _, _ -> },
            onDelete = {},
        )
    }
    editing?.let { r ->
        ReleaseDialog(
            release = r,
            onDismiss = { editing = null },
            onPublish = { _, _, _, _, _, _, _, _ -> },
            onEdit = { id, on, percent, audience, mandatory ->
                editing = null
                onEdit(id, on, percent, audience, mandatory)
            },
            onDelete = { id ->
                editing = null
                onDelete(id)
            },
        )
    }
}

@Composable
private fun channelLabel(channel: String): String =
    if (channel == "beta") stringResource(Res.string.release_channel_beta)
    else stringResource(Res.string.release_channel_stable)

@Composable
private fun ReleaseDialog(
    release: UiAdminRelease?,
    onDismiss: () -> Unit,
    onPublish: (Int, String, String, String, String?, Int, String, Boolean) -> Unit,
    onEdit: (String, Boolean, Int, String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var code by remember(release?.id) { mutableStateOf("") }
    var name by remember(release?.id) { mutableStateOf("") }
    var url by remember(release?.id) { mutableStateOf("") }
    var notes by remember(release?.id) { mutableStateOf("") }
    var channel by remember(release?.id) { mutableStateOf("stable") }
    var on by remember(release?.id) { mutableStateOf(release?.enabled ?: true) }
    var mandatory by remember(release?.id) { mutableStateOf(release?.mandatory ?: false) }
    var armedDelete by remember(release?.id) { mutableStateOf(false) }
    var percent by remember(release?.id) { mutableStateOf((release?.percent ?: 100).toString()) }
    var audience by remember(release?.id) { mutableStateOf(release?.audience ?: "all") }
    val percentValue = percent.toIntOrNull()?.takeIf { it in 0..100 }
    val codeValue = code.toIntOrNull()?.takeIf { it > 0 }
    val publishOk = codeValue != null && name.isNotBlank() && url.trim().startsWith("https://")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (release == null) stringResource(Res.string.release_publish)
                else stringResource(Res.string.release_card, release.versionName, release.versionCode),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (release == null) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(9) },
                        label = { Text(stringResource(Res.string.release_version_code)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        label = { Text(stringResource(Res.string.release_version_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it.trim() },
                        label = { Text(stringResource(Res.string.release_url)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(stringResource(Res.string.release_notes)) },
                        minLines = 2,
                    )
                    TextButton(onClick = { channel = if (channel == "stable") "beta" else "stable" }) {
                        Text("${stringResource(Res.string.release_channel_label)}: ${channelLabel(channel)}")
                    }
                } else {
                    TextButton(onClick = { on = !on }) {
                        Text(if (on) stringResource(Res.string.rollout_turn_off) else stringResource(Res.string.rollout_turn_on))
                    }
                }
                TextButton(onClick = { mandatory = !mandatory }) {
                    Text(if (mandatory) stringResource(Res.string.release_mandatory_on) else stringResource(Res.string.release_mandatory_off))
                }
                OutlinedTextField(
                    value = percent,
                    onValueChange = { percent = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text(stringResource(Res.string.rollout_percent_label)) },
                    singleLine = true,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(1, 5, 25, 50, 100).forEach { preset ->
                        TextButton(onClick = { percent = preset.toString() }) { Text("$preset%") }
                    }
                }
                TextButton(
                    onClick = {
                        // Cycles Everyone -> Verified only -> Admins only -> Everyone.
                        audience = when (audience) { "all" -> "verified"; "verified" -> "admin"; else -> "all" }
                    },
                ) {
                    Text(audienceLabel(audience))
                }
                if (release != null) {
                    TextButton(
                        onClick = {
                            // Two taps: the first arms it, the second removes the build.
                            if (armedDelete) onDelete(release.id) else armedDelete = true
                        },
                    ) {
                        Text(
                            if (armedDelete) stringResource(Res.string.release_delete_confirm) else stringResource(Res.string.release_delete),
                            color = c.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = percentValue != null && (release != null || publishOk),
                onClick = {
                    val p = percentValue ?: return@TextButton
                    if (release == null) {
                        val version = codeValue ?: return@TextButton
                        onPublish(version, name.trim(), channel, url.trim(), notes.trim().takeIf { it.isNotEmpty() }, p, audience, mandatory)
                    } else {
                        onEdit(release.id, on, p, audience, mandatory)
                    }
                },
            ) { Text(stringResource(Res.string.rollout_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.rollout_cancel)) }
        },
    )
}
