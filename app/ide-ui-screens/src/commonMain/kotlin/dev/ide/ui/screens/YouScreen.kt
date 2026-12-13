package dev.ide.ui.screens

import dev.ide.ui.distinctKeys
import dev.ide.ui.backend.UiWithdrawReason
import dev.ide.ui.backend.localized
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import dev.ide.ui.components.SupportingOnContainer
import dev.ide.ui.components.dashedBorder
import dev.ide.ui.theme.CaShapes
import dev.ide.ui.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.ide.ui.dialog.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiMyVerification
import dev.ide.ui.backend.UiVerificationNotice
import dev.ide.ui.backend.UiMyProfile
import dev.ide.ui.backend.UiPublishedItem
import dev.ide.ui.backend.UiStoreSubmission
import dev.ide.ui.backend.UiSubmissionStatus
import dev.ide.ui.components.Eyebrow
import dev.ide.ui.components.LinearProgressIndicator
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.learn_section_title
import dev.ide.ui.generated.resources.you_delete_account_deleting
import dev.ide.ui.generated.resources.you_listing_more
import dev.ide.ui.generated.resources.you_listing_hide
import dev.ide.ui.generated.resources.you_listing_show
import dev.ide.ui.generated.resources.you_listing_delete
import dev.ide.ui.generated.resources.you_status_listing_hidden
import dev.ide.ui.generated.resources.you_delete_listing_title
import dev.ide.ui.generated.resources.you_delete_listing_body
import dev.ide.ui.generated.resources.you_delete_listing_name
import dev.ide.ui.generated.resources.you_delete_account_body
import dev.ide.ui.generated.resources.you_delete_account_title
import dev.ide.ui.generated.resources.you_delete_account
import dev.ide.ui.generated.resources.*
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.itemsKeyed
import dev.ide.ui.joinMeta
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The signed-in account's own page: who the store thinks you are, what you have sent it, and what is live.
 *
 * It exists because none of that was reachable. The publisher row carried a handle and a display name that
 * only the submit flow ever wrote (`user-` and eight characters of a uuid), no screen read it back, and
 * `mySubmissions` had no caller at all, so the one place a review decision could be seen in the app was a
 * notification that was itself not being delivered.
 *
 * Reading the submissions is therefore not only for display: the engine compares each one against the
 * state it last saw and raises a notification when it changed, so opening this screen is also how a
 * decision made while the app was closed gets noticed on a device that missed the push.
 */
@Composable
fun YouScreen(
    backend: IdeBackend,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens a published listing by its slug. */
    onOpenItem: (String) -> Unit = {},
    /** Opens the public profile page at a handle, which is what everyone else sees. */
    onOpenPublicProfile: (String) -> Unit = {},
    /** Starts the publish flow. Null in a build that cannot publish, which hides the button. */
    onPublish: (() -> Unit)? = null,
    /**
     * Starts the publish flow as a new version of an existing listing, by slug.
     *
     * The action a rejection actually calls for. Without it, answering one meant going to Publish and
     * picking the listing out of a list again, having just been looking at it.
     */
    onUpdateListing: ((String) -> Unit)? = null,
    /** Offers sign-in, for the case where the session ended while this screen was open. */
    onSignIn: () -> Unit = {},
    /**
     * Opens the review queue. Null in a build with no moderation transport.
     *
     * Drawn only when the profile says this account moderates, which almost none do. It is not what
     * permits anything: the queue and every decision on it are re-checked against `store_admins` by the
     * backend, so a build that passed this unconditionally would gain a screen full of refusals.
     */
    onModerate: (() -> Unit)? = null,
    /** Opens the Vodafone Cash payment screen for verification. Null hides the pay button. */
    onOpenPayment: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val signedIn = backend.store.authState().collectAsState().value.signedIn
    var epoch by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var profile by remember { mutableStateOf<UiMyProfile?>(null) }
    var submissions by remember { mutableStateOf<List<UiStoreSubmission>>(emptyList()) }
    var published by remember { mutableStateOf<List<UiPublishedItem>>(emptyList()) }
    var editing by remember { mutableStateOf(false) }
    // Deleting the whole account: the confirmation, the call in flight, and its failure if it had one.
    var confirmAccountDelete by remember { mutableStateOf(false) }
    var deletingAccount by remember { mutableStateOf(false) }
    var accountDeleteError by remember { mutableStateOf<String?>(null) }
    // The submission a Delete tap is asking about. Deleting removes the upload from the store, so it asks
    // first, and it names the version: a listing can have several here and the wrong one is the mistake
    // worth preventing.
    var pendingDelete by remember { mutableStateOf<UiStoreSubmission?>(null) }
    // The submission whose Withdraw was tapped: the dialog both confirms it and asks why.
    var pendingWithdraw by remember { mutableStateOf<UiStoreSubmission?>(null) }
    // Why a delete did not happen, from the backend. "That one is still in review" and "that one is
    // published" both name the next step, so they are shown as they were written.
    var deleteError by remember { mutableStateOf<String?>(null) }
    // A listing's own actions: Hide/Show answer at once, Delete asks for the name first. Their refusals
    // ("a moderator took this down") are shown under the app grid as the backend wrote them.
    var listingError by remember { mutableStateOf<String?>(null) }
    var pendingListingDelete by remember { mutableStateOf<UiPublishedItem?>(null) }
    // The Learning section: synced first, so a phone that just signed in shows the account's figures.
    var learning by remember { mutableStateOf<dev.ide.ui.backend.UiLearnAccount?>(null) }
    var lessonsStarted by remember { mutableStateOf(0) }
    LaunchedEffect(epoch, signedIn) {
        if (!signedIn) { learning = null; return@LaunchedEffect }
        runCatching { backend.learn.syncProgress() }
        learning = runCatching { backend.learn.account() }.getOrNull()?.takeIf { it.signedIn }
        lessonsStarted = runCatching { backend.learn.progress().completedByLesson.size }.getOrDefault(0)
    }

    LaunchedEffect(epoch, signedIn) {
        if (!signedIn) {
            loading = false
            profile = null
            return@LaunchedEffect
        }
        loading = true
        profile = runCatching { backend.store.myProfile() }.getOrNull()
        // Also what notices a review decision this device was never told about: the engine compares each
        // submission with the state it last recorded and posts a notification for anything that moved.
        submissions = runCatching { backend.store.mySubmissions() }.getOrDefault(emptyList())
        published = runCatching { backend.store.myPublishedItems() }.getOrDefault(emptyList())
        loading = false
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            DetailTopBar(
                // The page's own header carries the name, so the bar does not repeat it.
                title = stringResource(Res.string.you_title),
                isSaved = false,
                onBack = onBack,
            )
            val current = profile
            when {
                !signedIn -> SignedOut(onSignIn)
                loading && current == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                current == null -> Unreachable { epoch++ }
                editing -> ProfileForm(
                    backend = backend,
                    profile = current,
                    onCancel = { editing = false },
                    onSaved = { editing = false; epoch++ },
                )
                else -> YouPage(
                    backend = backend,
                    profile = current,
                    submissions = submissions,
                    published = published,
                    deleteError = deleteError,
                    accountDeleteError = accountDeleteError,
                    onEdit = { editing = true },
                    onModerate = onModerate?.takeIf { current.isModerator },
                    onOpenPayment = onOpenPayment,
                    onWithdraw = { submission -> pendingWithdraw = submission },
                    onUpdate = onUpdateListing,
                    onDelete = { deleteError = null; pendingDelete = it },
                    listingError = listingError,
                    onSetHidden = { item, hidden ->
                        listingError = null
                        scope.launch {
                            listingError = backend.store.setListingHidden(item.slug, hidden)
                            if (listingError == null) epoch++
                        }
                    },
                    onDeleteListing = { listingError = null; pendingListingDelete = it },
                    onOpenItem = onOpenItem,
                    onPublish = onPublish,
                    learning = rememberLocalized(learning) { l, t -> l?.localized(t) },
                    lessonsStarted = lessonsStarted,
                    onOpenPublicProfile = { onOpenPublicProfile(current.handle) },
                    onSignOut = {
                        backend.store.signOut()
                        // Back to where this was opened from: a signed-out You screen has nothing on it but
                        // an invitation to sign in again.
                        onBack()
                    },
                    onDeleteAccount = if (backend.store.accountDeletionAvailable()) {
                        { accountDeleteError = null; confirmAccountDelete = true }
                    } else {
                        null
                    },
                )
            }
        }
    }

    // Deleting the account cannot be undone, so it says exactly what goes, and that projects on the device stay.
    if (confirmAccountDelete) {
        AlertDialog(
            onDismissRequest = { if (!deletingAccount) confirmAccountDelete = false },
            title = { Text(stringResource(Res.string.you_delete_account_title)) },
            text = { Text(stringResource(Res.string.you_delete_account_body)) },
            confirmButton = {
                TextButton(
                    enabled = !deletingAccount,
                    onClick = {
                        deletingAccount = true
                        scope.launch {
                            val error = backend.store.deleteAccount()
                            deletingAccount = false
                            confirmAccountDelete = false
                            accountDeleteError = error
                            // Signed out now: a signed-out You screen has nothing on it, so leave it.
                            if (error == null) onBack()
                        }
                    },
                ) {
                    Text(
                        stringResource(if (deletingAccount) Res.string.you_delete_account_deleting else Res.string.you_delete_account),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !deletingAccount, onClick = { confirmAccountDelete = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }

    pendingListingDelete?.let { target ->
        DeleteListingDialog(
            target = target,
            onDismiss = { pendingListingDelete = null },
            delete = { backend.store.deleteListing(target.slug) },
            onDone = { error ->
                pendingListingDelete = null
                listingError = error
                if (error == null) epoch++
            },
        )
    }

    // Deleting takes the upload out of the store and can take the project row with it, so it asks. The
    // dialog is outside the list on purpose: the row it belongs to disappears the moment it succeeds.
    pendingWithdraw?.let { target ->
        val withdraw = { reason: UiWithdrawReason? ->
            pendingWithdraw = null
            scope.launch {
                backend.store.withdrawSubmission(target.itemId, target.version, reason?.wire)
                epoch++
            }
            Unit
        }
        AlertDialog(
            onDismissRequest = { pendingWithdraw = null },
            title = { Text(stringResource(Res.string.you_withdraw_title)) },
            text = {
                // Half of all withdrawn submissions never come back, and nothing said why. One tap answers it;
                // the answer is optional, so withdrawing without one stays a single extra tap.
                Column {
                    Text(stringResource(Res.string.you_withdraw_body, target.projectName, target.version))
                    Spacer(Modifier.height(8.dp))
                    listOf(
                        UiWithdrawReason.FIX to Res.string.you_withdraw_reason_fix,
                        UiWithdrawReason.LISTING to Res.string.you_withdraw_reason_listing,
                        UiWithdrawReason.SLOW to Res.string.you_withdraw_reason_slow,
                        UiWithdrawReason.CHANGED_MIND to Res.string.you_withdraw_reason_changed_mind,
                    ).forEach { (reason, label) ->
                        TextButton(onClick = { withdraw(reason) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(label), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { withdraw(null) }) { Text(stringResource(Res.string.you_withdraw_skip)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingWithdraw = null }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(Res.string.you_delete_title)) },
            text = {
                Text(stringResource(Res.string.you_delete_body, target.projectName, target.version))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        scope.launch {
                            deleteError = backend.store.deleteSubmission(target.itemId, target.version)
                            // Both lists change: the submission is gone, and so is the listing when that
                            // submission was the only thing behind it.
                            if (deleteError == null) epoch++
                        }
                    },
                ) {
                    Text(stringResource(Res.string.you_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}

/**
 * The signed-in page itself, once there is a profile to draw.
 *
 * Top to bottom it answers, in order: who am I here (the hero and the numbers), is anything waiting on me
 * (moderation, then submissions that are still open), what have I shipped (the app grid, which ends in the
 * way to ship the next one), and the account itself.
 *
 * Live submissions are not listed as submissions. Every one of them is already an app in the grid, and
 * listing them twice made the page read as twice as long as the account actually is; a listing's release
 * count is carried on its card instead.
 */
@Composable
private fun YouPage(
    backend: IdeBackend,
    profile: UiMyProfile,
    submissions: List<UiStoreSubmission>,
    published: List<UiPublishedItem>,
    deleteError: String?,
    accountDeleteError: String?,
    onEdit: () -> Unit,
    onModerate: (() -> Unit)?,
    onOpenPayment: (() -> Unit)?,
    onWithdraw: (UiStoreSubmission) -> Unit,
    onUpdate: ((String) -> Unit)?,
    onDelete: (UiStoreSubmission) -> Unit,
    listingError: String?,
    onSetHidden: (UiPublishedItem, Boolean) -> Unit,
    onDeleteListing: (UiPublishedItem) -> Unit,
    onOpenItem: (String) -> Unit,
    onPublish: (() -> Unit)?,
    onOpenPublicProfile: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: (() -> Unit)?,
    learning: dev.ide.ui.backend.UiLearnAccount? = null,
    lessonsStarted: Int = 0,
) {
    val open = submissions.filter { it.status != UiSubmissionStatus.PUBLISHED }
    val iconBySlug = published.associate { it.slug to it.iconPath }
    // A newer version of a live app that is still being looked at: the app's card says so, so the grid
    // does not claim the live version is the whole story.
    val pendingBySlug = open
        .filter { it.status == UiSubmissionStatus.SUBMITTED || it.status == UiSubmissionStatus.BUILDING }
        .groupBy { it.itemId }
        .mapValues { (_, list) -> list.first().version }
    val releases = submissions.filter { it.status == UiSubmissionStatus.PUBLISHED }
        .groupingBy { it.itemId }.eachCount()
    // Null is the Publish tile, which closes the grid so the next app has an obvious place to go.
    val cells: List<UiPublishedItem?> = published + if (onPublish != null) listOf(null) else emptyList()
    val rows = cells.chunked(2)

    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize()) { distinctKeys {
        item("head") {
            ProfileHero(
                backend = backend,
                displayName = profile.displayName,
                handle = profile.handle,
                avatarUrl = profile.avatarUrl,
                verified = profile.verified,
                bio = profile.bio,
                location = profile.location,
                linkUrl = profile.linkUrl,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                FilledTonalButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Symbol(CaSymbols.edit, contentDescription = null, size = 18.dp)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(Res.string.you_edit))
                }
            }
            Spacer(Modifier.height(20.dp))
            ProfileStats(
                listOf(
                    ProfileStat(CaSymbols.rocketLaunch, profile.publishedCount.toString(), stringResource(Res.string.you_stat_published)),
                    ProfileStat(CaSymbols.hourglassTop, profile.pendingCount.toString(), stringResource(Res.string.you_stat_review)),
                    ProfileStat(CaSymbols.person, compactCount(profile.followers), stringResource(Res.string.you_stat_followers)),
                    ProfileStat(CaSymbols.download, compactCount(profile.totalInstalls), stringResource(Res.string.you_stat_installs)),
                ),
            )
        }
        item("verified-plus") {
            VerifiedPlusCard(backend, isModerator = profile.isModerator)
            PublisherStudioPanel(backend, isModerator = profile.isModerator)
        }
        if (onModerate != null) {
            item("moderation") {
                Spacer(Modifier.height(12.dp))
                ModerationEntry(profile.moderationQueue, onModerate)
            }
        }
        if (open.isNotEmpty()) {
            item("submissions_head") {
                Spacer(Modifier.height(28.dp))
                ProfileSectionHeader(stringResource(Res.string.you_submissions), open.size)
                Spacer(Modifier.height(12.dp))
            }
            itemsKeyed(open, key = { "${it.itemId}:${it.version}" }) { submission ->
                SubmissionCard(
                    backend = backend,
                    submission = submission,
                    iconPath = iconBySlug[submission.itemId],
                    onWithdraw = { onWithdraw(submission) },
                    onUpdate = onUpdate?.let { start -> { start(submission.itemId) } },
                    onDelete = { onDelete(submission) },
                )
            }
            deleteError?.let { reason ->
                item("delete_error") {
                    Text(
                        reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
        }
        item("published_head") {
            Spacer(Modifier.height(28.dp))
            ProfileSectionHeader(stringResource(Res.string.you_published), published.size)
            Spacer(Modifier.height(12.dp))
            if (published.isEmpty()) {
                Muted(stringResource(Res.string.you_published_none))
                Spacer(Modifier.height(12.dp))
            }
            listingError?.let { reason ->
                Text(
                    reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                )
            }
        }
        itemsKeyed(rows.size, key = { "apps_$it" }) { r ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                    .padding(horizontal = 16.dp).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rows[r].forEach { cell ->
                    val cellModifier = Modifier.weight(1f).fillMaxHeight()
                    if (cell == null) {
                        PublishTile(onPublish ?: {}, cellModifier)
                    } else {
                        AppCard(
                            backend = backend,
                            item = cell,
                            pendingVersion = pendingBySlug[cell.slug],
                            releases = releases[cell.slug] ?: 0,
                            onOpen = { onOpenItem(cell.slug) },
                            onSetHidden = { hidden -> onSetHidden(cell, hidden) },
                            onDelete = { onDeleteListing(cell) },
                            onNewVersion = onUpdate?.let { start -> { start(cell.slug) } },
                            modifier = cellModifier,
                        )
                    }
                }
                // Alone on the page (nothing published yet) the Publish tile takes the whole row: half a
                // row of empty slot beside nothing reads as a layout that failed to load.
                if (rows[r].size == 1 && published.isNotEmpty()) Spacer(Modifier.weight(1f))
            }
        }
        if (learning != null) {
            item("learning") {
                Spacer(Modifier.height(16.dp))
                ProfileSectionHeader(stringResource(Res.string.learn_section_title))
                Spacer(Modifier.height(12.dp))
                LearnProfileCard(learning.streak, learning.bestStreak, lessonsStarted, learning.badges)
                Spacer(Modifier.height(12.dp))
            }
        }
        item("verified-status") {
            VerifiedStatusCard(backend, profileVerified = profile.verified)
        }
        item("verification") {
            VerificationNoticeCard(backend)
        }
        if (!profile.verified) {
            item("verification-request") {
                VerificationRequestCard(backend, onOpenPayment)
            }
        }
        item("account") {
            Spacer(Modifier.height(16.dp))
            ProfileSectionHeader(stringResource(Res.string.you_account))
            Spacer(Modifier.height(12.dp))
            AccountCard(onOpenPublicProfile, onSignOut, onDeleteAccount)
            accountDeleteError?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    } }
}

/**
 * Verified+ identity review and capability overview.
 *
 * Verification is reviewed by the team; paid capabilities are granted independently by trusted
 * server-side administration. This card never offers a client-side purchase or self-approval path.
 */
@Composable
private fun VerifiedPlusCard(backend: IdeBackend, isModerator: Boolean) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf<dev.ide.ui.backend.UiVerifiedPlusAccount?>(null) }
    var loading by remember { mutableStateOf(true) }
    var role by rememberSaveable { mutableStateOf("developer") }
    var evidence by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var adminRequests by remember { mutableStateOf<List<dev.ide.ui.backend.UiVerificationReviewRequest>>(emptyList()) }
    var adminUserId by rememberSaveable { mutableStateOf("") }
    var adminFeature by rememberSaveable { mutableStateOf("premium_profile") }
    var adminExpiry by rememberSaveable { mutableStateOf("") }
    var revokeId by rememberSaveable { mutableStateOf("") }
    var adminMessage by remember { mutableStateOf<String?>(null) }
    var adminBusy by remember { mutableStateOf(false) }
    var studioTheme by rememberSaveable { mutableStateOf("default") }
    var studioSlug by rememberSaveable { mutableStateOf("") }
    var studioBio by rememberSaveable { mutableStateOf("") }
    var studioBanner by rememberSaveable { mutableStateOf("") }
    var studioSkills by rememberSaveable { mutableStateOf("") }
    var studioLinks by rememberSaveable { mutableStateOf("") }
    var portfolioVisible by rememberSaveable { mutableStateOf(false) }
    var profileSaving by remember { mutableStateOf(false) }
    var profileMessage by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            account = runCatching { backend.store.myVerifiedPlus() }.getOrNull()
            loading = false
        }
    }
    LaunchedEffect(backend) { refresh() }
    LaunchedEffect(backend, isModerator) {
        if (isModerator) {
            adminRequests = runCatching { backend.store.adminVerifiedPlusRequests() }.getOrDefault(emptyList())
        }
    }
    val hasPremiumProfile = account?.entitlements?.any {
        it.featureKey == "premium_profile" && it.revokedAt == null
    } == true
    LaunchedEffect(backend, hasPremiumProfile) {
        if (hasPremiumProfile) {
            val profile = runCatching { backend.store.myVerifiedPlusProfile() }.getOrNull()
            if (profile != null) {
                studioTheme = profile.themeKey
                studioSlug = profile.portfolioSlug.orEmpty()
                studioBio = profile.bio.orEmpty()
                studioBanner = profile.bannerUrl.orEmpty()
                studioSkills = profile.skills.joinToString(", ")
                studioLinks = profile.externalLinks.joinToString("\n")
                portfolioVisible = profile.portfolioVisible
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!backend.store.verifiedPlusAvailable()) {
                Text(
                    "خدمات Verified+ غير مهيأة في إعدادات هذا البناء. ستظهر الأدوات، لكن العمليات لن تعمل حتى يكتمل إعداد الاتصال.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.error,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Verified+", style = MaterialTheme.typography.titleLarge, color = c.onSurface)
                    Text(
                        "توثيق المطور ومميزات الناشر المتقدمة",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
                Surface(shape = RoundedCornerShape(50), color = c.primaryContainer) {
                    Text("PLUS", style = MaterialTheme.typography.labelSmall, color = c.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                val current = account
                if (current == null) {
                    Text(
                        "تعذر تحميل حالة Verified+. تأكد من اتصالك بالإنترنت ثم أعد المحاولة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = ::refresh) { Text("إعادة المحاولة") }
                } else {
                    val status = current.requestStatus
                    Text(
                        when {
                            current.verified -> "حسابك موثق كـ " + (current.role ?: "ناشر")
                            status == "pending" -> "طلب التوثيق قيد المراجعة"
                            status == "rejected" -> "تم رفض آخر طلب. يمكنك إرسال طلب جديد."
                            status == "suspended" -> "حالة التوثيق موقوفة حاليًا"
                            else -> "حسابك لم يحصل على توثيق Verified+ بعد"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (current.verified) c.primary else c.onSurface,
                    )
                    if (current.entitlements.isNotEmpty()) {
                        Text("المميزات المسجلة", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                        current.entitlements.filter { it.revokedAt == null }.forEach { grant ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("✓", color = c.primary)
                                Spacer(Modifier.size(8.dp))
                                Text(grant.featureKey, style = MaterialTheme.typography.bodyMedium, color = c.onSurface)
                                Spacer(Modifier.weight(1f))
                                Text(grant.expiresAt?.take(10) ?: "دائم", style = MaterialTheme.typography.labelSmall,
                                    color = c.onSurfaceVariant)
                            }
                        }
                    }
                    if (hasPremiumProfile) {
                        androidx.compose.material3.HorizontalDivider()
                        Text("Premium Profile", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                        Text("خصص شكل ملفك واعرض معرض أعمالك وروابطك.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        Text("الثيم", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("default", "midnight", "ocean", "sunset", "forest", "neon").forEach { theme ->
                                if (studioTheme == theme) {
                                    Button(onClick = { studioTheme = theme }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                        Text(theme)
                                    }
                                } else {
                                    OutlinedButton(onClick = { studioTheme = theme }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                        Text(theme)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(value = studioSlug, onValueChange = { studioSlug = it.lowercase() },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Portfolio slug") }, singleLine = true)
                        OutlinedTextField(value = studioBio, onValueChange = { studioBio = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("نبذة Premium") }, minLines = 2, maxLines = 4)
                        OutlinedTextField(value = studioBanner, onValueChange = { studioBanner = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Banner image URL") }, singleLine = true)
                        OutlinedTextField(value = studioSkills, onValueChange = { studioSkills = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Skills — افصل بينها بفاصلة") }, minLines = 2, maxLines = 3)
                        OutlinedTextField(value = studioLinks, onValueChange = { studioLinks = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("External links — رابط بكل سطر") }, minLines = 2, maxLines = 4)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("إظهار Portfolio للعامة", modifier = Modifier.weight(1f), color = c.onSurface)
                            OutlinedButton(onClick = { portfolioVisible = !portfolioVisible }) {
                                Text(if (portfolioVisible) "ظاهر" else "مخفي")
                            }
                        }
                        Button(
                            enabled = !profileSaving,
                            onClick = {
                                profileSaving = true
                                profileMessage = null
                                val dto = dev.ide.ui.backend.UiVerifiedPlusProfile(
                                    bannerUrl = studioBanner.trim().takeIf { it.isNotEmpty() },
                                    themeKey = studioTheme,
                                    portfolioSlug = studioSlug.trim().takeIf { it.isNotEmpty() },
                                    portfolioVisible = portfolioVisible,
                                    bio = studioBio.trim().takeIf { it.isNotEmpty() },
                                    skills = studioSkills.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                                    externalLinks = studioLinks.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                                )
                                scope.launch {
                                    val failure = backend.store.saveVerifiedPlusProfile(dto)
                                    profileSaving = false
                                    profileMessage = failure ?: "تم حفظ إعدادات Premium Profile."
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (profileSaving) "جارٍ الحفظ..." else "حفظ Premium Profile") }
                        profileMessage?.let { Text(it, color = if (it.startsWith("تم")) c.primary else c.error,
                            style = MaterialTheme.typography.bodySmall) }
                    } else {
                        Text("تعديل Premium Profile يحتاج تفعيل ميزة premium_profile على حسابك.",
                            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    if (!current.verified && status != "pending" && status != "suspended") {
                        Text("نوع الحساب المطلوب", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("developer" to "Developer", "publisher" to "Publisher", "studio" to "Studio").forEach { (value, label) ->
                                if (role == value) {
                                    Button(onClick = { role = value }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                        Text(label)
                                    }
                                } else {
                                    OutlinedButton(onClick = { role = value }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                        Text(label)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = evidence,
                            onValueChange = { evidence = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("روابط أعمالك وأدلة الهوية") },
                            placeholder = { Text("ضع كل رابط في سطر منفصل") },
                            minLines = 2,
                            maxLines = 5,
                            enabled = !sending,
                        )
                        Text("حتى 10 روابط، كل رابط في سطر منفصل.", style = MaterialTheme.typography.labelSmall,
                            color = c.onSurfaceVariant)
                        Button(
                            enabled = !sending && evidence.isNotBlank(),
                            onClick = {
                                val links = evidence.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                                sending = true
                                error = null
                                message = null
                                scope.launch {
                                    val failure = backend.store.requestVerifiedPlusVerification(role, links)
                                    sending = false
                                    if (failure == null) {
                                        message = "تم إرسال طلبك للمراجعة بنجاح."
                                        refresh()
                                    } else error = failure
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (sending) "جارٍ الإرسال..." else "إرسال طلب التوثيق")
                        }
                    }
                }
            }
            message?.let { Text(it, color = c.primary, style = MaterialTheme.typography.bodySmall) }
            error?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
            if (isModerator) {
                androidx.compose.material3.HorizontalDivider()
                Text("إدارة Verified+ (للمشرفين)", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                if (adminRequests.isEmpty()) {
                    Text("لا توجد طلبات توثيق معلّقة.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                } else {
                    adminRequests.forEach { request ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(request.requestedRole.uppercase() + " · " + request.userId, style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                            Text(request.evidence.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = !adminBusy, onClick = {
                                    adminBusy = true
                                    scope.launch {
                                        val failure = backend.store.adminReviewVerifiedPlusRequest(request.id, true)
                                        adminBusy = false
                                        adminMessage = failure ?: "تم قبول طلب التوثيق."
                                        adminRequests = runCatching { backend.store.adminVerifiedPlusRequests() }.getOrDefault(emptyList())
                                    }
                                }) { Text("قبول") }
                                OutlinedButton(enabled = !adminBusy, onClick = {
                                    adminBusy = true
                                    scope.launch {
                                        val failure = backend.store.adminReviewVerifiedPlusRequest(request.id, false, "Rejected by moderator")
                                        adminBusy = false
                                        adminMessage = failure ?: "تم رفض طلب التوثيق."
                                        adminRequests = runCatching { backend.store.adminVerifiedPlusRequests() }.getOrDefault(emptyList())
                                    }
                                }) { Text("رفض") }
                            }
                        }
                    }
                }
                Text("منح ميزة لحساب", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                OutlinedTextField(value = adminUserId, onValueChange = { adminUserId = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("User UUID") }, singleLine = true)
                val adminFeatureOptions = listOf(
                    "premium_profile" to "الملف الشخصي المميز",
                    "profile_themes" to "ثيمات الملف الشخصي",
                    "publisher_studio" to "استوديو الناشر",
                    "developer_portfolio" to "معرض أعمال المطور",
                    "featured_content" to "المحتوى المثبّت والمميز",
                    "advanced_analytics" to "التحليلات المتقدمة",
                    "download_insights" to "إحصائيات التنزيلات",
                    "publisher_announcements" to "إعلانات الناشر",
                    "team_management" to "إدارة فريق الناشر",
                    "exclusive_posts" to "المنشورات الحصرية",
                    "priority_messages" to "أولوية الرسائل",
                    "developer_api" to "واجهة Developer API",
                    "github_sync" to "مزامنة GitHub",
                    "release_manager" to "إدارة الإصدارات",
                    "verified_collections" to "المجموعات الموثقة",
                    "ownership_protection" to "حماية ملكية المشاريع",
                    "creator_spotlight" to "إبراز صانع المحتوى",
                    "early_access" to "الوصول المبكر",
                    "priority_support" to "الدعم ذي الأولوية",
                )
                var featureMenuExpanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { featureMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            adminFeatureOptions.firstOrNull { it.first == adminFeature }?.second
                                ?: adminFeature,
                        )
                    }
                    DropdownMenu(
                        expanded = featureMenuExpanded,
                        onDismissRequest = { featureMenuExpanded = false },
                    ) {
                        adminFeatureOptions.forEach { (key, title) ->
                            DropdownMenuItem(
                                text = { Text(title) },
                                onClick = {
                                    adminFeature = key
                                    featureMenuExpanded = false
                                },
                            )
                        }
                    }
                }
                Text(
                    "اختار ميزة واحدة فقط لكل عملية منح. قبول التوثيق لا يفعّل أي ميزة تلقائيًا.",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.onSurfaceVariant,
                )
                OutlinedTextField(value = adminExpiry, onValueChange = { adminExpiry = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Expiry ISO-8601 (اختياري)") }, singleLine = true)
                Button(
                    enabled = !adminBusy && adminUserId.isNotBlank() && adminFeature.isNotBlank(),
                    onClick = {
                        adminBusy = true
                        scope.launch {
                            val failure = backend.store.adminGrantVerifiedPlus(adminUserId.trim(), adminFeature.trim(),
                                adminExpiry.trim().takeIf { it.isNotBlank() })
                            adminBusy = false
                            adminMessage = failure ?: "تم منح الميزة."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("منح الميزة") }
                Text("سحب ميزة", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                OutlinedTextField(value = revokeId, onValueChange = { revokeId = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Entitlement UUID") }, singleLine = true)
                OutlinedButton(
                    enabled = !adminBusy && revokeId.isNotBlank(),
                    onClick = {
                        adminBusy = true
                        scope.launch {
                            val failure = backend.store.adminRevokeVerifiedPlus(revokeId.trim(), "Revoked by moderator")
                            adminBusy = false
                            adminMessage = failure ?: "تم سحب الميزة."
                            revokeId = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("سحب الميزة") }
                adminMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                    color = if (it.startsWith("تم")) c.primary else c.error) }
            }
            Text(
                "التوثيق لا يمنح كل المميزات تلقائيًا؛ يتم تفعيل كل ميزة حسب صلاحيات الحساب من الخادم.",
                style = MaterialTheme.typography.labelSmall,
                color = c.onSurfaceVariant,
            )
        }
    }
}


@Composable
private fun PublisherStudioPanel(backend: IdeBackend, isModerator: Boolean) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    var expanded by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var analytics by remember { mutableStateOf<dev.ide.ui.backend.UiPublisherAnalytics?>(null) }
    var keys by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherApiKey>>(emptyList()) }
    var featured by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherFeaturedItem>>(emptyList()) }
    var announcements by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherAnnouncement>>(emptyList()) }
    var collections by remember { mutableStateOf<List<dev.ide.ui.backend.UiVerifiedCollection>>(emptyList()) }
    var teams by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherTeam>>(emptyList()) }
    var teamInvitations by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherTeamInvitation>>(emptyList()) }
    var teamMembers by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherTeamMember>>(emptyList()) }
    var teamAudit by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherTeamAuditEntry>>(emptyList()) }
    var collectionItems by remember { mutableStateOf<List<dev.ide.ui.backend.UiVerifiedCollectionItem>>(emptyList()) }
    var githubRepositories by remember { mutableStateOf<List<dev.ide.ui.backend.UiGitHubRepository>>(emptyList()) }
    var githubConnections by remember { mutableStateOf<List<dev.ide.ui.backend.UiGitHubConnection>>(emptyList()) }
    var githubSnapshots by remember { mutableStateOf<List<dev.ide.ui.backend.UiGitHubReleaseSnapshot>>(emptyList()) }
    var githubConnectionId by rememberSaveable { mutableStateOf("") }
    var githubStoreItemSlug by rememberSaveable { mutableStateOf("") }
    var githubAssetName by rememberSaveable { mutableStateOf("") }
    var adminClaims by remember { mutableStateOf<List<dev.ide.ui.backend.UiProjectOwnershipClaim>>(emptyList()) }
    var teamName by rememberSaveable { mutableStateOf("") }
    var teamSlug by rememberSaveable { mutableStateOf("") }
    var collectionId by rememberSaveable { mutableStateOf("") }
    var collectionProjectId by rememberSaveable { mutableStateOf("") }
    var collectionPosition by rememberSaveable { mutableStateOf("0") }
    var claims by remember { mutableStateOf<List<dev.ide.ui.backend.UiProjectOwnershipClaim>>(emptyList()) }
    var posts by remember { mutableStateOf<List<dev.ide.ui.backend.UiPublisherExclusivePost>>(emptyList()) }
    var secret by remember { mutableStateOf<String?>(null) }
    var keyName by rememberSaveable { mutableStateOf("CodeFlash integration") }
    var keyScopes by rememberSaveable { mutableStateOf("projects:read") }
    var itemType by rememberSaveable { mutableStateOf("project") }
    var itemId by rememberSaveable { mutableStateOf("") }
    var itemPosition by rememberSaveable { mutableStateOf("1") }
    var editingAnnouncementId by rememberSaveable { mutableStateOf<String?>(null) }
    var announcementTitle by rememberSaveable { mutableStateOf("") }
    var announcementBody by rememberSaveable { mutableStateOf("") }
    var announcementLink by rememberSaveable { mutableStateOf("") }
    var collectionTitle by rememberSaveable { mutableStateOf("") }
    var collectionDescription by rememberSaveable { mutableStateOf("") }
    var visibility by rememberSaveable { mutableStateOf("public") }
    var teamId by rememberSaveable { mutableStateOf("") }
    var inviteUserId by rememberSaveable { mutableStateOf("") }
    var inviteRole by rememberSaveable { mutableStateOf("developer") }
    var teamProjectId by rememberSaveable { mutableStateOf("") }
    var teamPermission by rememberSaveable { mutableStateOf("read") }
    var claimProjectId by rememberSaveable { mutableStateOf("") }
    var claimEvidence by rememberSaveable { mutableStateOf("") }
    var postTitle by rememberSaveable { mutableStateOf("") }
    var postBody by rememberSaveable { mutableStateOf("") }
    var audience by rememberSaveable { mutableStateOf("followers") }
    var requiredFeature by rememberSaveable { mutableStateOf("") }
    var audienceTeamId by rememberSaveable { mutableStateOf("") }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            try {
                analytics = backend.store.publisherAnalytics()
                keys = backend.store.publisherApiKeys()
                featured = backend.store.publisherFeaturedItems()
                announcements = backend.store.publisherAnnouncements()
                collections = backend.store.verifiedCollections()
                teams = backend.store.publisherTeams()
                teamInvitations = backend.store.publisherTeamInvitations()
                if (teamId.isNotBlank()) { teamMembers = backend.store.publisherTeamMembers(teamId); teamAudit = backend.store.publisherTeamAudit(teamId) }
                if (collectionId.isNotBlank()) collectionItems = backend.store.verifiedCollectionItems(collectionId)
                githubConnections = backend.store.githubConnections()
                claims = backend.store.publisherOwnershipClaims()
                if (isModerator) adminClaims = backend.store.adminPublisherOwnershipClaims()
                posts = backend.store.publisherExclusivePosts()
            } catch (t: Throwable) {
                error = t.message ?: "تعذر تحميل بيانات Publisher Studio."
            } finally { loading = false }
        }
    }
    LaunchedEffect(backend) { refresh() }
    Surface(
        shape = RoundedCornerShape(24.dp), color = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (!backend.store.verifiedPlusAvailable()) {
                Text(
                    "الاتصال بخدمات Publisher Studio غير مهيأ. تظهر الأقسام للتعرّف عليها، لكن الحفظ والمزامنة يحتاجان إعداد الاتصال.",
                    color = c.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Publisher Studio", style = MaterialTheme.typography.titleLarge, color = c.onSurface)
                    Text("إدارة أدوات الناشر والمحتوى والتكاملات", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                OutlinedButton(onClick = { expanded = !expanded; if (expanded) refresh() }) {
                    Text(if (expanded) "إغلاق" else "فتح")
                }
            }
            if (expanded) {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
                notice?.let { Text(it, color = c.primary, style = MaterialTheme.typography.bodySmall) }
                analytics?.let {
                    Text("Analytics", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                    Text("Profile views: " + it.profileViews + " · Project views: " + it.projectViews +
                        " · Downloads: " + it.downloads + " · Unique downloads: " + (it.uniqueDownloads ?: 0),
                        color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }

                androidx.compose.material3.HorizontalDivider()
                Text("Developer API Keys", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                OutlinedTextField(keyName, { keyName = it }, Modifier.fillMaxWidth(), label = { Text("اسم المفتاح") }, singleLine = true)
                OutlinedTextField(keyScopes, { keyScopes = it }, Modifier.fillMaxWidth(),
                    label = { Text("Scopes مفصولة بفواصل") }, singleLine = true)
                Button(enabled = !busy && keyName.isNotBlank(), onClick = {
                    busy = true; secret = null; error = null
                    scope.launch {
                        val result = backend.store.createPublisherApiKey(keyName, keyScopes.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct())
                        busy = false
                        if (result == null) error = "تعذر إنشاء المفتاح. تأكد من ميزة developer_api."
                        else { secret = result.secret; notice = "انسخ السر الآن؛ لن يظهر مرة أخرى."; keys = backend.store.publisherApiKeys() }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("إنشاء API Key") }
                secret?.let {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text("Secret (مرة واحدة): " + it, color = c.error, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { secret = null }) { Text("إخفاء السر") }
                }
                keys.forEach { key ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(key.name, color = c.onSurface)
                            Text(key.scopes.joinToString(), color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(enabled = !busy && key.revokedAt == null, onClick = {
                            scope.launch { error = backend.store.revokePublisherApiKey(key.id); keys = backend.store.publisherApiKeys() }
                        }) { Text(if (key.revokedAt == null) "إلغاء" else "ملغى") }
                    }
                }

                androidx.compose.material3.HorizontalDivider()
                Text("Featured Content", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { itemType = "project" }) { Text(if (itemType == "project") "✓ Project" else "Project") }
                    OutlinedButton(onClick = { itemType = "post" }) { Text(if (itemType == "post") "✓ Post" else "Post") }
                }
                OutlinedTextField(itemId, { itemId = it }, Modifier.fillMaxWidth(), label = { Text("Project/Post ID") }, singleLine = true)
                OutlinedTextField(itemPosition, { itemPosition = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Position 1–5") }, singleLine = true)
                Button(enabled = !busy && itemId.isNotBlank() && (itemPosition.toIntOrNull()?.let { it in 1..5 } == true), onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.addPublisherFeaturedItem(itemType,itemId.trim(),itemPosition.toInt())
                        busy = false; featured = backend.store.publisherFeaturedItems()
                        if (error == null) { notice = "تمت إضافة العنصر."; itemId = "" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("إضافة عنصر مميز") }
                featured.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.itemType + ": " + item.itemId + " · #" + item.position, Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { scope.launch { error = backend.store.removePublisherFeaturedItem(item.id); featured = backend.store.publisherFeaturedItems() } }) { Text("إزالة") }
                    }
                }

                androidx.compose.material3.HorizontalDivider()
                Text("Publisher Announcements", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                OutlinedTextField(announcementTitle, { announcementTitle = it }, Modifier.fillMaxWidth(), label = { Text("عنوان الإعلان") }, singleLine = true)
                OutlinedTextField(announcementBody, { announcementBody = it }, Modifier.fillMaxWidth(), label = { Text("نص الإعلان") }, minLines = 2)
                OutlinedTextField(announcementLink, { announcementLink = it }, Modifier.fillMaxWidth(), label = { Text("رابط HTTPS اختياري") }, singleLine = true)
                Button(enabled = !busy && announcementTitle.isNotBlank() && announcementBody.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.savePublisherAnnouncement(editingAnnouncementId,announcementTitle,announcementBody,announcementLink.ifBlank { null },null)
                        busy = false; announcements = backend.store.publisherAnnouncements()
                        if (error == null) { notice = "تم حفظ الإعلان كمسودة."; editingAnnouncementId = null; announcementTitle = ""; announcementBody = ""; announcementLink = "" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("حفظ إعلان") }
                announcements.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.title, color = c.onSurface)
                            Text(if (a.publishedAt != null && a.disabledAt == null) "منشور" else "مسودة/متوقف", color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = {
                            editingAnnouncementId = a.id
                            announcementTitle = a.title
                            announcementBody = a.body
                            announcementLink = a.linkUrl.orEmpty()
                            notice = "تعديل الإعلان المحدد."
                        }) { Text("تعديل") }
                        TextButton(onClick = { scope.launch {
                            error = backend.store.setPublisherAnnouncementActive(a.id, a.publishedAt == null || a.disabledAt != null)
                            announcements = backend.store.publisherAnnouncements()
                        } }) { Text(if (a.publishedAt != null && a.disabledAt == null) "إيقاف" else "نشر") }
                    }
                }

                androidx.compose.material3.HorizontalDivider()
                Text("Verified Collections", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                OutlinedTextField(collectionTitle, { collectionTitle = it }, Modifier.fillMaxWidth(), label = { Text("اسم المجموعة") }, singleLine = true)
                OutlinedTextField(collectionDescription, { collectionDescription = it }, Modifier.fillMaxWidth(), label = { Text("الوصف") }, minLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("public","unlisted","private").forEach { v -> OutlinedButton(onClick = { visibility = v }) { Text(if (visibility == v) "✓ " + v else v) } }
                }
                Button(enabled = !busy && collectionTitle.trim().length >= 2, onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.createVerifiedCollection(collectionTitle,collectionDescription,visibility)
                        busy = false; collections = backend.store.verifiedCollections()
                        if (error == null) { notice = "تم إنشاء المجموعة."; collectionTitle = ""; collectionDescription = "" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("إنشاء مجموعة") }
                collections.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.title + " · " + item.visibility, Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { collectionId = item.id; scope.launch { collectionItems = backend.store.verifiedCollectionItems(item.id) } }) { Text("اختيار") }
                        TextButton(onClick = { scope.launch { error = backend.store.deleteVerifiedCollection(item.id); collections = backend.store.verifiedCollections() } }) { Text("حذف") }
                    }
                }
                OutlinedTextField(collectionId, { collectionId = it }, Modifier.fillMaxWidth(), label = { Text("Collection UUID") }, singleLine = true)
                OutlinedTextField(collectionProjectId, { collectionProjectId = it }, Modifier.fillMaxWidth(), label = { Text("Project ID لإضافته") }, singleLine = true)
                OutlinedTextField(collectionPosition, { collectionPosition = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("ترتيب العنصر") }, singleLine = true)
                Button(enabled = !busy && collectionId.isNotBlank() && collectionProjectId.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.addVerifiedCollectionItem(collectionId,collectionProjectId,collectionPosition.toIntOrNull() ?: 0)
                        busy = false
                        if (error == null) { notice = "تمت إضافة المشروع للمجموعة."; collectionProjectId = ""; collectionItems = backend.store.verifiedCollectionItems(collectionId) }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("إضافة مشروع للمجموعة") }
                if (collectionId.isNotBlank()) {
                    Text("عناصر المجموعة المحددة", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                    collectionItems.forEachIndexed { index, item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${index + 1}. ${item.projectId}", Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                            TextButton(enabled = index > 0 && !busy, onClick = {
                                val ids = collectionItems.map { it.projectId }.toMutableList()
                                val swap = ids[index - 1]; ids[index - 1] = ids[index]; ids[index] = swap
                                scope.launch { busy = true; error = backend.store.reorderVerifiedCollectionItems(collectionId, ids); collectionItems = backend.store.verifiedCollectionItems(collectionId); busy = false }
                            }) { Text("↑") }
                            TextButton(enabled = index < collectionItems.lastIndex && !busy, onClick = {
                                val ids = collectionItems.map { it.projectId }.toMutableList()
                                val swap = ids[index + 1]; ids[index + 1] = ids[index]; ids[index] = swap
                                scope.launch { busy = true; error = backend.store.reorderVerifiedCollectionItems(collectionId, ids); collectionItems = backend.store.verifiedCollectionItems(collectionId); busy = false }
                            }) { Text("↓") }
                            TextButton(enabled = !busy, onClick = {
                                scope.launch { busy = true; error = backend.store.removeVerifiedCollectionItem(collectionId, item.projectId); collectionItems = backend.store.verifiedCollectionItems(collectionId); busy = false }
                            }) { Text("إزالة") }
                        }
                    }
                }

                androidx.compose.material3.HorizontalDivider()
                Text("Team Management", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                teams.forEach { team ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(team.name + " · " + team.slug + " · " + team.role, Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { teamId = team.id; scope.launch { teamMembers = backend.store.publisherTeamMembers(team.id); teamAudit = backend.store.publisherTeamAudit(team.id) } }) { Text("إدارة") }
                    }
                }
                OutlinedTextField(teamName, { teamName = it }, Modifier.fillMaxWidth(), label = { Text("اسم الفريق") }, singleLine = true)
                OutlinedTextField(teamSlug, { teamSlug = it.lowercase() }, Modifier.fillMaxWidth(), label = { Text("Team slug") }, singleLine = true)
                Button(enabled = !busy && teamName.length >= 2 && teamSlug.length >= 3, onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.createPublisherTeam(teamName,teamSlug)
                        busy = false; teams = backend.store.publisherTeams()
                        if (error == null) { notice = "تم إنشاء الفريق."; teamName = ""; teamSlug = ""; teamId = teams.firstOrNull()?.id.orEmpty() }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("إنشاء فريق") }
                OutlinedTextField(teamId, { teamId = it }, Modifier.fillMaxWidth(), label = { Text("Team UUID") }, singleLine = true)
                if (teamId.isNotBlank()) {
                    Text("أعضاء الفريق", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                    teamMembers.forEach { member ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(member.userId, color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                                Text(member.role + (member.joinedAt?.let { " · " + it } ?: ""), color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                            if (member.role != "owner") {
                                TextButton(enabled = !busy, onClick = { scope.launch { busy = true; error = backend.store.setPublisherTeamMemberRole(teamId, member.userId, if (member.role == "admin") "developer" else "admin"); teamMembers = backend.store.publisherTeamMembers(teamId); teamAudit = backend.store.publisherTeamAudit(teamId); busy = false } }) { Text(if (member.role == "admin") "اجعله Developer" else "اجعله Admin") }
                                TextButton(enabled = !busy, onClick = { scope.launch { busy = true; error = backend.store.removePublisherTeamMember(teamId, member.userId); teamMembers = backend.store.publisherTeamMembers(teamId); teamAudit = backend.store.publisherTeamAudit(teamId); busy = false } }) { Text("إزالة") }
                            }
                        }
                    }
                    Text("سجل نشاط الفريق", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                    teamAudit.forEach { entry -> Text(entry.action + " · " + (entry.actorId ?: "system") + " · " + entry.createdAt, color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                }
                OutlinedTextField(inviteUserId, { inviteUserId = it }, Modifier.fillMaxWidth(), label = { Text("User UUID") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { inviteRole = "developer" }) { Text(if (inviteRole == "developer") "✓ Developer" else "Developer") }
                    OutlinedButton(onClick = { inviteRole = "admin" }) { Text(if (inviteRole == "admin") "✓ Admin" else "Admin") }
                }
                Button(enabled = !busy && teamId.isNotBlank() && inviteUserId.isNotBlank(), onClick = {
                    busy = true
                    scope.launch { error = backend.store.invitePublisherTeamMember(teamId,inviteUserId,inviteRole); busy = false; if (error == null) notice = "تم إرسال الدعوة." }
                }, modifier = Modifier.fillMaxWidth()) { Text("دعوة عضو") }
                OutlinedTextField(teamProjectId, { teamProjectId = it }, Modifier.fillMaxWidth(), label = { Text("Project ID للفريق") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("read","release","manage").forEach { p -> OutlinedButton(onClick = { teamPermission = p }) { Text(if (teamPermission == p) "✓ " + p else p) } }
                }
                Button(enabled = !busy && teamId.isNotBlank() && teamProjectId.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.setPublisherTeamProject(teamId,teamProjectId,teamPermission)
                        busy = false
                        if (error == null) { notice = "تم تحديث صلاحية المشروع."; teamProjectId = "" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("ربط مشروع بالفريق") }
                teamInvitations.filter { it.status == "pending" }.forEach { invitation ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("دعوة فريق: " + invitation.teamId + " · " + invitation.role, Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { scope.launch { error = backend.store.respondPublisherTeamInvitation(invitation.id,true); teamInvitations = backend.store.publisherTeamInvitations() } }) { Text("قبول") }
                        TextButton(onClick = { scope.launch { error = backend.store.respondPublisherTeamInvitation(invitation.id,false); teamInvitations = backend.store.publisherTeamInvitations() } }) { Text("رفض") }
                    }
                }

                androidx.compose.material3.HorizontalDivider()
                Text("GitHub Integration", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                Text("اربط حساب GitHub، اختر مستودعًا، واستورد الإصدارات كمسودات تنتظر موافقتك قبل النشر.", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Button(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        val url = backend.store.startGitHubAuthorization()
                        busy = false
                        if (url != null && url.startsWith("https://github.com/login/oauth/authorize")) {
                            runCatching { uriHandler.openUri(url) }.onFailure { error = it.message ?: "تعذر فتح GitHub" }
                            notice = "أكمل تفويض CodeFlash في GitHub ثم ارجع للتطبيق."
                        } else error = url ?: "تعذر بدء ربط GitHub. تأكد من إعداد أسرار OAuth في Supabase."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("ربط حساب GitHub") }
                Button(enabled = !busy, onClick = {
                    scope.launch { busy = true; githubRepositories = backend.store.githubRepositories(); busy = false
                        if (githubRepositories.isEmpty()) notice = "لا توجد مستودعات متاحة أو لم يكتمل ربط GitHub بعد."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("تحميل مستودعات GitHub") }
                githubRepositories.forEach { repository ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(repository.fullName, color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                            Text((if (repository.isPrivate) "Private" else "Public") + " · " + repository.defaultBranch, color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true
                                error = backend.store.connectGitHubRepository(repository.id, repository.fullName)
                                githubConnections = backend.store.githubConnections()
                                busy = false
                                if (error == null) notice = "تم ربط المستودع."
                            }
                        }) { Text("ربط") }
                    }
                }
                Text("المستودعات المرتبطة", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                githubConnections.forEach { connection ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(connection.repositoryFullName, Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                            TextButton(enabled = !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    error = backend.store.syncGitHubReleases(connection.id)
                                    githubSnapshots = backend.store.githubReleaseSnapshots(connection.id)
                                    githubConnectionId = connection.id
                                    if (error == null) notice = "تم استيراد الإصدارات كمسودات تنتظر مراجعتك."
                                    busy = false
                                }
                            }) { Text("مزامنة Releases") }
                        }
                        if (githubConnectionId == connection.id) {
                            OutlinedTextField(githubStoreItemSlug, { githubStoreItemSlug = it.trim().lowercase() }, Modifier.fillMaxWidth(), label = { Text("Store item slug (مشروعك المنشور)") }, singleLine = true)
                            OutlinedTextField(githubAssetName, { githubAssetName = it }, Modifier.fillMaxWidth(), label = { Text("اسم ملف ZIP داخل GitHub Release") }, singleLine = true)
                            githubSnapshots.forEach { snapshot ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(snapshot.releaseName.ifBlank { snapshot.tagName }, color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                                        Text(snapshot.tagName + " · " + snapshot.approvalStatus, color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (snapshot.approvalStatus == "pending") {
                                        TextButton(enabled = !busy, onClick = {
                                            scope.launch {
                                                busy = true
                                                error = backend.store.approveGitHubRelease(connection.id, snapshot.githubReleaseId)
                                                githubSnapshots = backend.store.githubReleaseSnapshots(connection.id)
                                                busy = false
                                            }
                                        }) { Text("اعتماد الاستيراد") }
                                    } else if (snapshot.approvalStatus == "approved" && snapshot.preparedVersionId == null) {
                                        TextButton(enabled = !busy && githubStoreItemSlug.isNotBlank() && githubAssetName.endsWith(".zip", ignoreCase = true), onClick = {
                                            scope.launch {
                                                busy = true
                                                error = backend.store.prepareGitHubStoreSubmission(connection.id, snapshot.githubReleaseId, githubStoreItemSlug, githubAssetName)
                                                githubSnapshots = backend.store.githubReleaseSnapshots(connection.id)
                                                if (error == null) notice = "تم إرسال الإصدار إلى قائمة مراجعة المتجر."
                                                busy = false
                                            }
                                        }) { Text("إرسال إصدار ZIP لمراجعة المتجر") }
                                    } else if (snapshot.preparedVersionId != null) {
                                        Text("تم إرسال الإصدار للمراجعة · " + snapshot.preparedVersionId.orEmpty().take(8), color = c.primary, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(enabled = !busy, onClick = {
                    scope.launch { busy = true; error = backend.store.revokeGitHub(); githubConnections = backend.store.githubConnections(); busy = false }
                }, modifier = Modifier.fillMaxWidth()) { Text("فصل GitHub") }

                androidx.compose.material3.HorizontalDivider()
                Text("Ownership Protection", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                OutlinedTextField(claimProjectId, { claimProjectId = it }, Modifier.fillMaxWidth(), label = { Text("Project ID") }, singleLine = true)
                OutlinedTextField(claimEvidence, { claimEvidence = it }, Modifier.fillMaxWidth(), label = { Text("أدلة الملكية، رابط بكل سطر") }, minLines = 2)
                Button(enabled = !busy && claimProjectId.isNotBlank() && claimEvidence.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.submitPublisherOwnershipClaim(claimProjectId,claimEvidence.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct())
                        busy = false; claims = backend.store.publisherOwnershipClaims()
                        if (error == null) { notice = "تم إرسال المطالبة."; claimProjectId = ""; claimEvidence = "" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("إرسال مطالبة ملكية") }
                claims.forEach { claim -> Text(claim.projectId + " · " + claim.status, color = c.onSurface, style = MaterialTheme.typography.bodySmall) }
                if (isModerator) {
                    Text("مراجعة مطالبات الملكية", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                    adminClaims.forEach { claim ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(claim.projectId + " · " + claim.id, color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                            Text(claim.evidence.joinToString("\n"), color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { scope.launch { error = backend.store.reviewPublisherOwnershipClaim(claim.id,true); adminClaims = backend.store.adminPublisherOwnershipClaims() } }) { Text("قبول") }
                                TextButton(onClick = { scope.launch { error = backend.store.reviewPublisherOwnershipClaim(claim.id,false); adminClaims = backend.store.adminPublisherOwnershipClaims() } }) { Text("رفض") }
                            }
                        }
                    }
                }

                androidx.compose.material3.HorizontalDivider()
                Text("Exclusive Posts", style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                OutlinedTextField(postTitle, { postTitle = it }, Modifier.fillMaxWidth(), label = { Text("العنوان") }, singleLine = true)
                OutlinedTextField(postBody, { postBody = it }, Modifier.fillMaxWidth(), label = { Text("المحتوى") }, minLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("followers","team","entitled").forEach { v -> OutlinedButton(onClick = { audience = v }) { Text(if (audience == v) "✓ " + v else v) } }
                }
                if (audience == "team") OutlinedTextField(audienceTeamId,{ audienceTeamId = it },Modifier.fillMaxWidth(),label={Text("Team UUID")},singleLine=true)
                if (audience == "entitled") OutlinedTextField(requiredFeature,{ requiredFeature = it },Modifier.fillMaxWidth(),label={Text("Feature key")},singleLine=true)
                Button(enabled = !busy && postTitle.isNotBlank() && postBody.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        error = backend.store.savePublisherExclusivePost(null,postTitle,postBody,audience,
                            requiredFeature.takeIf { audience == "entitled" && it.isNotBlank() },
                            audienceTeamId.takeIf { audience == "team" && it.isNotBlank() })
                        busy = false; posts = backend.store.publisherExclusivePosts()
                        if (error == null) { notice = "تم حفظ المنشور الحصري."; postTitle = ""; postBody = "" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("حفظ منشور حصري") }
                posts.forEach { post ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(post.title + " · " + post.audience, Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { scope.launch { error = backend.store.deletePublisherExclusivePost(post.id); posts = backend.store.publisherExclusivePosts() } }) { Text("حذف") }
                    }
                }
                OutlinedButton(onClick = ::refresh, enabled = !loading && !busy, modifier = Modifier.fillMaxWidth()) { Text("تحديث البيانات") }
            }
        }
    }
}

/**
 * Shown on your own profile while you are not verified: a gradient card in the app's own container colours,
 * a short line on what verification gives, and a request button. The request goes to the admin, who decides
 * in the Verify tab. It can be dismissed for this visit; it comes back next time you open the page.
 */
@Composable
private fun VerificationRequestCard(backend: IdeBackend, onPay: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var dismissed by rememberSaveable { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    if (dismissed) return

    fun request() {
        if (sending || sent) return
        sending = true
        error = null
        scope.launch {
            val failure = runCatching { backend.store.requestVerificationRenewal(null) }
                .getOrElse { it.message ?: "Could not send the request" }
            sending = false
            if (failure == null) sent = true else error = failure
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer)))
            .padding(18.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Symbol(CaSymbols.verified, contentDescription = null, size = 26.dp, tint = c.onPrimaryContainer, filled = true)
                Text(
                    stringResource(Res.string.verify_request_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { dismissed = true }) {
                    Text(stringResource(Res.string.verify_request_later), color = c.onPrimaryContainer)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(Res.string.verify_request_body),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onPrimaryContainer.copy(alpha = 0.85f),
            )
            error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = c.error)
            }
            Spacer(Modifier.height(12.dp))
            if (sent) {
                Surface(shape = RoundedCornerShape(50), color = c.onPrimaryContainer.copy(alpha = 0.12f)) {
                    Text(
                        stringResource(Res.string.verify_notice_sent),
                        style = MaterialTheme.typography.labelLarge,
                        color = c.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { request() }, enabled = !sending) {
                        Text(stringResource(Res.string.verify_request_button))
                    }
                    if (onPay != null) {
                        OutlinedButton(onClick = onPay) {
                            Text(stringResource(Res.string.verify_request_pay))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The verification reminder: a ring that shows the days left out of five, a short line, and a small Renew
 * button that asks the admin.
 *
 * It only appears while a reminder is due. The server picks a random time each day in the last five days,
 * so it does not show up at the same hour every time. "Got it" marks the reminder read so it stays away.
 */
@Composable
private fun VerificationNoticeCard(backend: IdeBackend) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<UiVerificationNotice?>(null) }
    var visible by remember { mutableStateOf(false) }
    var renewed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val due = runCatching { backend.store.verificationNotices() }
            .getOrDefault(emptyList())
            .firstOrNull { !it.read }
        if (due != null) {
            notice = due
            visible = true
        }
    }

    fun dismiss() {
        val id = notice?.id
        visible = false
        if (id != null) scope.launch { runCatching { backend.store.markVerificationNoticesRead(listOf(id)) } }
    }

    fun renew() {
        if (sending || renewed) return
        sending = true
        error = null
        scope.launch {
            val failure = runCatching { backend.store.requestVerificationRenewal(null) }
                .getOrElse { it.message ?: "Could not send the request" }
            sending = false
            if (failure == null) renewed = true else error = failure
        }
    }

    notice?.let { n ->
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = c.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // No days left means the verification has already run out: say so, with the date it ran to.
                    val expired = n.daysLeft <= 0
                    DaysRing(daysLeft = if (expired) 0 else n.daysLeft, total = 5, size = 60.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(
                                if (expired) Res.string.verify_expired_notice_title else Res.string.verify_notice_title,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = c.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        if (expired) {
                            n.verifiedUntil?.take(10)?.let { until ->
                                Text(
                                    stringResource(Res.string.verify_expired_notice_body, until),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.onSurfaceVariant,
                                )
                            }
                        } else {
                            Text(
                                stringResource(Res.string.verify_notice_days, n.daysLeft),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                            )
                        }
                        error?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = c.error)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (renewed) {
                                Surface(shape = RoundedCornerShape(50), color = c.primaryContainer) {
                                    Text(
                                        stringResource(Res.string.verify_notice_sent),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            } else {
                                OutlinedButton(onClick = { renew() }, enabled = !sending) {
                                    Text(stringResource(Res.string.verify_notice_renew))
                                }
                            }
                            TextButton(onClick = { dismiss() }) {
                                Text(stringResource(Res.string.verify_notice_dismiss))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The publisher's verified status, kept on the You screen: the days left and the date it runs to while it holds,
 * and the date it ran out with a renew button once it has lapsed. Hidden for anyone who never verified.
 */
@Composable
private fun VerifiedStatusCard(backend: IdeBackend, profileVerified: Boolean) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<UiMyVerification?>(null) }
    var renewed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val result = runCatching { backend.store.myVerification() }
        status = result.getOrNull()
        if (status == null) {
            // The status call did not come back. The verification reminders carry the same end date and days
            // left, and that lookup is the one that already works, so the card reads them from there instead.
            val notice = runCatching { backend.store.verificationNotices() }.getOrDefault(emptyList())
                .firstOrNull { it.verifiedUntil != null }
            if (notice != null) {
                status = UiMyVerification(
                    verified = notice.daysLeft > 0,
                    verifiedUntil = notice.verifiedUntil,
                    daysLeft = notice.daysLeft,
                )
            }
        }
    }

    // Shown only once the end is close (the last five days, like the reminders) or after it has run out.
    val s = status ?: return
    val verified = s.verified
    val until = s.verifiedUntil?.take(10)
    if (!verified && until == null) return
    if (verified && s.daysLeft > VERIFIED_TOTAL_DAYS) return
    // A permanent verification has no end date: no countdown and no renewal, just the lifetime state.
    val permanent = verified && until == null

    fun renew() {
        if (sending || renewed) return
        sending = true
        error = null
        scope.launch {
            val failure = runCatching { backend.store.requestVerificationRenewal(null) }
                .getOrElse { it.message ?: "Could not send the request" }
            sending = false
            if (failure == null) renewed = true else error = failure
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (permanent) {
                DaysRing(daysLeft = VERIFIED_TOTAL_DAYS, total = VERIFIED_TOTAL_DAYS, size = 60.dp, center = "\u221E")
            } else {
                DaysRing(daysLeft = if (verified) s.daysLeft else 0, total = VERIFIED_TOTAL_DAYS, size = 60.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        when {
                            permanent -> Res.string.verified_status_permanent_title
                            verified -> Res.string.verified_status_title
                            else -> Res.string.verified_status_expired_title
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = c.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                if (permanent) {
                    Text(
                        stringResource(Res.string.verified_status_permanent_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(shape = RoundedCornerShape(50), color = c.primaryContainer) {
                        Text(
                            stringResource(Res.string.verified_status_permanent_pill),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else if (verified) {
                    Text(
                        stringResource(Res.string.verify_notice_days, s.daysLeft),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                    until?.let {
                        Text(
                            stringResource(Res.string.verified_status_until, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        stringResource(Res.string.verified_status_expired_until, until.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
                if (!permanent) {
                error?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.error)
                }
                Spacer(Modifier.height(8.dp))
                if (renewed) {
                    Surface(shape = RoundedCornerShape(50), color = c.primaryContainer) {
                        Text(
                            stringResource(Res.string.verify_notice_sent),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    OutlinedButton(onClick = { renew() }, enabled = !sending) {
                        Text(stringResource(Res.string.verify_notice_renew))
                    }
                }
                }
            }
        }
    }
}

private const val VERIFIED_TOTAL_DAYS = 5

/** A ring that fills by the days left out of [total], with the number in the middle. */
@Composable
private fun DaysRing(daysLeft: Int, total: Int, size: Dp, center: String? = null) {
    val c = MaterialTheme.colorScheme
    val fraction = daysLeft.coerceIn(0, total).toFloat() / total
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx()
            drawArc(
                c.surfaceContainerHighest,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(stroke),
            )
            drawArc(
                c.primary,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        if (center != null) {
            Text(center, style = MaterialTheme.typography.headlineSmall, color = c.primary)
        } else {
            Text(daysLeft.toString(), style = MaterialTheme.typography.titleMedium, color = c.onSurface)
        }
    }
}

/**
 * The way in to the review queue.
 *
 * A card of its own rather than a button in the account group: moderating is not something the owner of
 * this profile does to their own account. The count is the largest thing on it because whether anything
 * is waiting is the only reason to tap it.
 */
@Composable
private fun ModerationEntry(waiting: Int, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(24.dp),
        color = c.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.onSecondaryContainer.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(CaSymbols.gavel, contentDescription = null, size = 22.dp, tint = c.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(Res.string.you_moderation),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = c.onSecondaryContainer,
                )
                SupportingOnContainer(
                    if (waiting > 0) {
                        stringResource(Res.string.you_moderation_waiting, waiting)
                    } else {
                        stringResource(Res.string.you_moderation_clear)
                    },
                    onContainer = c.onSecondaryContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (waiting > 0) {
                Surface(shape = CircleShape, color = c.primary) {
                    Text(
                        compactCount(waiting),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.onPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            } else {
                Symbol(CaSymbols.chevronRight, contentDescription = null, size = 22.dp, tint = c.onSecondaryContainer)
            }
        }
    }
}

/** The glyph a status is drawn with where there is no app icon to show instead. */
private fun statusGlyph(status: UiSubmissionStatus): Char = when (status) {
    UiSubmissionStatus.SUBMITTED -> CaSymbols.hourglassTop
    UiSubmissionStatus.BUILDING -> CaSymbols.construction
    UiSubmissionStatus.CHANGES_REQUESTED -> CaSymbols.rateReview
    UiSubmissionStatus.REJECTED -> CaSymbols.block
    UiSubmissionStatus.PUBLISHED -> CaSymbols.checkCircle
}

/**
 * One submission that is still open: in review, building, or answered with something to do.
 *
 * Shows the app's own icon when the listing has one, so "Nimbus Weather 1.1.0 is in review" is
 * recognisably the Nimbus in the grid below, and the status glyph otherwise.
 */
@Composable
private fun SubmissionCard(
    backend: IdeBackend,
    submission: UiStoreSubmission,
    iconPath: String?,
    onWithdraw: () -> Unit,
    onUpdate: (() -> Unit)? = null,
    /** Offered for a decision that is finished with: a rejection is not a thing to keep looking at. */
    onDelete: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val rejected = submission.status == UiSubmissionStatus.REJECTED
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = c.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (iconPath != null) {
                    ListingIcon(backend, iconPath, size = 44.dp)
                } else {
                    val (container, content) = statusColors(submission.status)
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(container),
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(statusGlyph(submission.status), contentDescription = null, size = 22.dp, tint = content)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        submission.projectName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(Res.string.you_version, submission.version),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
                StatusChip(submission.status)
            }
            // The note is the whole point of a rejection, so it is labelled as what it is. Unlabelled, a
            // paragraph under a red chip could be read as a description of the project rather than the
            // reason it was turned down and the thing to fix.
            submission.note?.takeIf { it.isNotBlank() }?.let { note ->
                Spacer(Modifier.height(12.dp))
                val noteContainer = if (rejected) c.errorContainer else c.surfaceContainerHighest
                val noteContent = if (rejected) c.onErrorContainer else c.onSurfaceVariant
                Surface(shape = RoundedCornerShape(16.dp), color = noteContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Eyebrow(
                            when (submission.status) {
                                UiSubmissionStatus.REJECTED -> stringResource(Res.string.you_reason_rejected)
                                UiSubmissionStatus.CHANGES_REQUESTED -> stringResource(Res.string.you_reason_changes)
                                else -> stringResource(Res.string.you_reason_note)
                            },
                            color = noteContent,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = noteContent)
                    }
                }
            }
            val canWithdraw = submission.status == UiSubmissionStatus.SUBMITTED
            // A decision that asked for something is the one case with an obvious next step, so the step
            // is here rather than three screens away.
            val canUpdate = onUpdate != null &&
                (rejected || submission.status == UiSubmissionStatus.CHANGES_REQUESTED)
            // Only for a refusal. A live version is the listing's history and a pending one is withdrawn
            // first, so offering Delete on either would be offering something the store refuses.
            val canDelete = onDelete != null && rejected
            if (canWithdraw || canUpdate || canDelete) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (canUpdate) {
                        FilledTonalButton(onUpdate!!) {
                            Symbol(CaSymbols.upload, contentDescription = null, size = 18.dp)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(Res.string.you_update))
                        }
                    }
                    if (canWithdraw) {
                        OutlinedButton(onWithdraw) { Text(stringResource(Res.string.submit_withdraw)) }
                    }
                    if (canDelete) {
                        TextButton(onDelete!!) {
                            Text(stringResource(Res.string.you_delete), color = c.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun statusColors(status: UiSubmissionStatus): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (status) {
        UiSubmissionStatus.SUBMITTED, UiSubmissionStatus.BUILDING -> c.secondaryContainer to c.onSecondaryContainer
        UiSubmissionStatus.CHANGES_REQUESTED -> c.tertiaryContainer to c.onTertiaryContainer
        UiSubmissionStatus.REJECTED -> c.errorContainer to c.onErrorContainer
        UiSubmissionStatus.PUBLISHED -> c.primaryContainer to c.onPrimaryContainer
    }
}

@Composable
private fun StatusChip(status: UiSubmissionStatus) {
    val (container, content) = statusColors(status)
    val label = when (status) {
        UiSubmissionStatus.SUBMITTED -> stringResource(Res.string.you_status_submitted)
        UiSubmissionStatus.BUILDING -> stringResource(Res.string.you_status_building)
        UiSubmissionStatus.CHANGES_REQUESTED -> stringResource(Res.string.you_status_changes)
        UiSubmissionStatus.REJECTED -> stringResource(Res.string.you_status_rejected)
        UiSubmissionStatus.PUBLISHED -> stringResource(Res.string.you_status_published)
    }
    Surface(shape = CircleShape, color = container) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/**
 * One of the account's apps, as a tile in a two-column grid: the icon large, because it is the thing a
 * publisher recognises their work by, then where it stands.
 *
 * A listing whose first version was never accepted is in this grid too, so the status line says so; with
 * only a version line it would read as published.
 */
@Composable
private fun AppCard(
    backend: IdeBackend,
    item: UiPublishedItem,
    pendingVersion: String?,
    releases: Int,
    onOpen: () -> Unit,
    onSetHidden: (Boolean) -> Unit,
    onDelete: () -> Unit,
    /** Sends a new version of this listing. Null where this build cannot publish. */
    onNewVersion: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    // An unpublished listing keeps its published version, so the version alone does not make it live.
    val takenDown = item.status == "unpublished"
    val live = item.publishedVersion != null && !takenDown
    var menuOpen by remember { mutableStateOf(false) }
    Surface(onClick = onOpen, shape = RoundedCornerShape(24.dp), color = c.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                ListingIcon(backend, item.iconPath, size = 56.dp)
                Spacer(Modifier.weight(1f))
                Box {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).clickable { menuOpen = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(
                            CaSymbols.moreVert,
                            contentDescription = stringResource(Res.string.you_listing_more, item.title),
                            size = 20.dp,
                            tint = c.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (onNewVersion != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.you_new_version)) },
                                leadingIcon = { Symbol(CaSymbols.upload, contentDescription = null, size = 20.dp) },
                                onClick = { menuOpen = false; onNewVersion() },
                            )
                        }
                        if (item.status == "approved" && item.publishedVersion != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.you_listing_hide)) },
                                onClick = { menuOpen = false; onSetHidden(true) },
                            )
                        }
                        if (item.hiddenByOwner) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.you_listing_show)) },
                                onClick = { menuOpen = false; onSetHidden(false) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.you_listing_delete), color = c.error) },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                item.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = c.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.summary.isNotBlank()) {
                Text(
                    item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (live) c.primary else if (item.status == "rejected") c.error else c.outline),
                )
                val state = if (takenDown) {
                    stringResource(
                        if (item.hiddenByOwner) Res.string.you_status_listing_hidden
                        else Res.string.you_status_listing_unpublished,
                    )
                } else item.publishedVersion?.let { v ->
                    listOfNotNull(
                        "v$v",
                        releases.takeIf { it > 1 }?.let { pluralStringResource(Res.plurals.you_releases, it, it) },
                    ).joinMeta()
                } ?: when (item.status) {
                    "rejected" -> stringResource(Res.string.you_status_listing_rejected)
                    "unpublished" -> stringResource(Res.string.you_status_listing_unpublished)
                    else -> stringResource(Res.string.you_status_listing_pending)
                }
                Text(
                    state,
                    style = MaterialTheme.typography.labelMedium,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (pendingVersion != null && live) {
                Spacer(Modifier.height(8.dp))
                Surface(shape = CircleShape, color = c.secondaryContainer) {
                    Row(
                        Modifier.padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Symbol(CaSymbols.hourglassTop, contentDescription = null, size = 14.dp, tint = c.onSecondaryContainer)
                        Text(
                            listOf("v$pendingVersion", stringResource(Res.string.you_status_submitted)).joinMeta(),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.onSecondaryContainer,
                            maxLines = 1,
                        )
                    }
                }
            }
            // On the card, not only in the menu: updating a live app is the thing a publisher comes back
            // here to do, and it used to be reachable only by starting a new publish and hoping the form
            // guessed the listing. Left off while a version is in review (the badge above says so) and on a
            // listing that was never accepted, whose next step is "Fix and send again" on its submission.
            if (onNewVersion != null && live && pendingVersion == null) {
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = onNewVersion,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Symbol(CaSymbols.upload, contentDescription = null, size = 16.dp)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(Res.string.you_new_version), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Asks before a listing is deleted, by having its name typed: the delete cannot be undone, and on a grid
 * of similar cards the wrong one is the mistake worth preventing.
 */
@Composable
private fun DeleteListingDialog(
    target: UiPublishedItem,
    onDismiss: () -> Unit,
    delete: suspend () -> String?,
    onDone: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var typed by remember(target.slug) { mutableStateOf("") }
    var deleting by remember(target.slug) { mutableStateOf(false) }
    val matches = typed.trim().equals(target.title.trim(), ignoreCase = true)
    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = { Text(stringResource(Res.string.you_delete_listing_title, target.title)) },
        text = {
            Column {
                Text(stringResource(Res.string.you_delete_listing_body, target.title))
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    enabled = !deleting,
                    label = { Text(stringResource(Res.string.you_delete_listing_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = matches && !deleting,
                onClick = {
                    deleting = true
                    scope.launch {
                        val error = delete()
                        deleting = false
                        onDone(error)
                    }
                },
            ) {
                Text(
                    stringResource(if (deleting) Res.string.you_delete_account_deleting else Res.string.you_listing_delete),
                    color = if (matches && !deleting) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !deleting, onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

/** The last cell of the app grid: an empty slot, dashed, that is the way to fill it. */
@Composable
private fun PublishTile(onPublish: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.heightIn(min = 168.dp).clip(RoundedCornerShape(24.dp))
            .dashedBorder(c.outline, cornerRadius = 24.dp)
            .clickable(onClick = onPublish),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
            Box(
                Modifier.size(52.dp).clip(CaShapes.SquareAction).background(c.primary),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(CaSymbols.add, contentDescription = null, size = 28.dp, tint = c.onPrimary)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(Res.string.you_publish),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = c.primary,
            )
        }
    }
}

/** The account's own controls, grouped as one card at the foot of the page. */
@Composable
private fun AccountCard(
    onOpenPublicProfile: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: (() -> Unit)?,
) {
    val c = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = c.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column {
            AccountRow(CaSymbols.visibility, stringResource(Res.string.you_view_public), c.onSurface, onOpenPublicProfile)
            AccountDivider()
            AccountRow(CaSymbols.accountCircle, stringResource(Res.string.you_sign_out), c.onSurface, onSignOut, chevron = false)
            if (onDeleteAccount != null) {
                AccountDivider()
                AccountRow(CaSymbols.delete, stringResource(Res.string.you_delete_account), c.error, onDeleteAccount, chevron = false)
            }
        }
    }
}

@Composable
private fun AccountRow(glyph: Char, label: String, tint: Color, onClick: () -> Unit, chevron: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Symbol(glyph, contentDescription = null, size = 22.dp, tint = tint)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint, modifier = Modifier.weight(1f))
        if (chevron) Symbol(CaSymbols.chevronRight, contentDescription = null, size = 20.dp, tint = c.onSurfaceVariant)
    }
}

@Composable
private fun AccountDivider() = Box(
    Modifier.fillMaxWidth().padding(start = 56.dp).height(1.dp)
        .background(MaterialTheme.colorScheme.outlineVariant),
)

/**
 * A listing's own app icon, falling back to a glyph tile.
 *
 * The same media cache the Explore cards' icons use, so an icon is fetched once per device and a listing
 * looks the same here as it does in the store. The fallback is not a blank plate: an item whose first
 * version is still in review has no published icon yet, and neither does one that shipped none.
 */
@Composable
private fun ListingIcon(backend: IdeBackend, iconPath: String?, size: Dp) {
    val c = MaterialTheme.colorScheme
    val file by produceState<String?>(null, iconPath, backend) {
        value = iconPath?.let { runCatching { backend.store.screenshotFile(it) }.getOrNull() }
    }
    Surface(
        shape = RoundedCornerShape(size * 0.28f),
        color = c.primaryContainer,
        modifier = Modifier.size(size),
    ) {
        val path = file
        if (path != null) {
            ShotImage(backend, path, ContentScale.Crop, Modifier.fillMaxSize())
        } else {
            Box(contentAlignment = Alignment.Center) {
                Symbol(CaSymbols.deployedCode, contentDescription = null, size = size * 0.5f, tint = c.onPrimaryContainer)
            }
        }
    }
}

/**
 * The edit form.
 *
 * The handle is checked against the backend as it is typed, because it is the one field that can be
 * refused for a reason no client-side rule can see. The answer is advisory: saving asks again, and the
 * backend's answer is the one that decides.
 */
@Composable
private fun ProfileForm(
    backend: IdeBackend,
    profile: UiMyProfile,
    onCancel: () -> Unit,
    onSaved: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.displayName) }
    var handle by remember { mutableStateOf(profile.handle) }
    var bio by remember { mutableStateOf(profile.bio.orEmpty()) }
    var location by remember { mutableStateOf(profile.location.orEmpty()) }
    var link by remember { mutableStateOf(profile.linkUrl.orEmpty()) }
    var handleFree by remember { mutableStateOf<Boolean?>(null) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(handle) {
        handleFree = null
        if (handle == profile.handle || handle.isBlank()) return@LaunchedEffect
        // Typing is faster than a round trip, and every keystroke does not deserve one.
        delay(400)
        handleFree = runCatching { backend.store.handleAvailable(handle) }.getOrNull()
    }

    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 20.dp)) {
        item("form") {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.you_field_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = handle,
                onValueChange = { handle = it.trim().lowercase() },
                label = { Text(stringResource(Res.string.you_field_handle)) },
                prefix = { Text("@") },
                singleLine = true,
                isError = handleFree == false,
                supportingText = {
                    Text(
                        when (handleFree) {
                            true -> stringResource(Res.string.you_handle_free)
                            false -> stringResource(Res.string.you_handle_taken)
                            null -> stringResource(Res.string.you_handle_rules)
                        },
                        color = when (handleFree) {
                            false -> c.error
                            else -> c.onSurfaceVariant
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(Res.string.you_handle_note),
                style = MaterialTheme.typography.bodySmall,
                color = c.outline,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it },
                label = { Text(stringResource(Res.string.you_field_bio)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = location,
                onValueChange = { location = it },
                label = { Text(stringResource(Res.string.you_field_location)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = { Text(stringResource(Res.string.you_field_link)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = c.error)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        message = null
                        scope.launch {
                            val error = backend.store.saveProfile(
                                handle = handle,
                                displayName = name,
                                bio = bio.ifBlank { null },
                                location = location.ifBlank { null },
                                linkUrl = link.ifBlank { null },
                            )
                            saving = false
                            if (error == null) onSaved() else message = error
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(Res.string.save))
                }
                OutlinedButton(onClick = onCancel, enabled = !saving, modifier = Modifier.weight(1f)) {
                    Text(stringResource(Res.string.cancel))
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SignedOut(onSignIn: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(Res.string.you_signed_out),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onSignIn) { Text(stringResource(Res.string.you_sign_in)) }
    }
}

@Composable
private fun Unreachable(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(Res.string.you_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onRetry) { Text(stringResource(Res.string.retry)) }
    }
}

@Composable
private fun Muted(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 20.dp),
)
