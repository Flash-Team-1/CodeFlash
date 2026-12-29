package dev.ide.ui.screens

import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.pm_target_banking_home
import dev.ide.ui.generated.resources.pm_target_calendar_day
import dev.ide.ui.generated.resources.pm_target_chat_bubble
import dev.ide.ui.generated.resources.pm_target_checkout
import dev.ide.ui.generated.resources.pm_target_course_player
import dev.ide.ui.generated.resources.pm_target_fitness_ring
import dev.ide.ui.generated.resources.pm_target_flight_card
import dev.ide.ui.generated.resources.pm_target_food_delivery
import dev.ide.ui.generated.resources.pm_target_login_form
import dev.ide.ui.generated.resources.pm_target_music_mini
import dev.ide.ui.generated.resources.pm_target_news_front
import dev.ide.ui.generated.resources.pm_target_notification
import dev.ide.ui.generated.resources.pm_target_photo_grid
import dev.ide.ui.generated.resources.pm_target_podcast_episode
import dev.ide.ui.generated.resources.pm_target_price_tag
import dev.ide.ui.generated.resources.pm_target_product_row
import dev.ide.ui.generated.resources.pm_target_profile_card
import dev.ide.ui.generated.resources.pm_target_recipe_card
import dev.ide.ui.generated.resources.pm_target_smart_home
import dev.ide.ui.generated.resources.pm_target_stat_tile
import dev.ide.ui.generated.resources.pm_target_toggle_panel
import dev.ide.ui.generated.resources.pm_target_travel_detail
import dev.ide.ui.generated.resources.pm_target_wallet_balance
import dev.ide.ui.generated.resources.pm_target_weather_now
import dev.ide.ui.generated.resources.pm_target_workout_plan
import org.jetbrains.compose.resources.StringResource

/**
 * One target screen to rebuild: an original CodeFlash design, authored here
 * as a Compose spec. [solutionCode] is rendered as the target and scored
 * against; the player never sees it, only its render. [starterCode] is the
 * empty canvas both racers begin from.
 */
data class PreviewMatchTarget(
    val id: String,
    val difficulty: Int,
    val title: StringResource,
    val solutionCode: String,
) {
    val starterCode: String get() = STARTER
}

/**
 * The 25 target screens, 9 easy / 8 medium / 8 hard. The ids are the same
 * list the server picks from (023_preview_match.sql `preview_match_targets`);
 * the two must stay in step, because the server names the target and this
 * catalogue renders it.
 */
object PreviewMatchTargets {
    val all: List<PreviewMatchTarget> = listOf(
        // ---- Easy -------------------------------------------------------------------------------
        target("pm-profile-card", 1, Res.string.pm_target_profile_card, """
            Column(Modifier.fillMaxSize().background(Color(0xFFF4F6FB)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF6C5CE7)),
                    contentAlignment = Alignment.Center) {
                    Text("N", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
                Text("Nour El Din", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1B1E2B))
                Text("Android developer · Cairo", fontSize = 14.sp, color = Color(0xFF6B7280))
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C5CE7))) {
                        Text("Follow")
                    }
                    OutlinedButton(onClick = {}) { Text("Message") }
                }
            }
        """),
        target("pm-weather-now", 1, Res.string.pm_target_weather_now, """
            Column(Modifier.fillMaxSize().background(Color(0xFF2D9CDB)).padding(24.dp)) {
                Text("Alexandria", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Tuesday, light breeze", color = Color(0xFFD6F0FF), fontSize = 14.sp)
                Spacer(Modifier.height(28.dp))
                Text("24°", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold)
                Text("Sunny all afternoon", color = Color.White, fontSize = 16.sp)
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("H 27°", color = Color.White, fontSize = 15.sp)
                    Text("L 19°", color = Color.White, fontSize = 15.sp)
                    Text("Wind 12 km/h", color = Color.White, fontSize = 15.sp)
                }
            }
        """),
        target("pm-music-mini", 1, Res.string.pm_target_music_mini, """
            Row(Modifier.fillMaxWidth().background(Color(0xFF17171F)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFE84393)),
                    contentAlignment = Alignment.Center) {
                    Text("♪", color = Color.White, fontSize = 26.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Midnight Circuit", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("Flash Team Sessions", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { 0.42f }, color = Color(0xFFE84393),
                        modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.width(14.dp))
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White),
                    contentAlignment = Alignment.Center) {
                    Text("▶", color = Color(0xFF17171F), fontSize = 20.sp)
                }
            }
        """),
        target("pm-price-tag", 1, Res.string.pm_target_price_tag, """
            Column(Modifier.fillMaxWidth().background(Color.White).padding(20.dp)) {
                Text("WIRELESS EARBUDS", fontSize = 12.sp, color = Color(0xFF6B7280), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Pulse Buds Pro", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("EGP 1,899", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0E9F6E))
                    Spacer(Modifier.width(10.dp))
                    Text("EGP 2,499", fontSize = 15.sp, color = Color(0xFF9CA3AF))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFFFE8E8)).padding(6.dp)) {
                        Text("-24%", color = Color(0xFFD64545), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = {}, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF111827))) {
                    Text("Add to cart")
                }
            }
        """),
        target("pm-login-form", 1, Res.string.pm_target_login_form, """
            Column(Modifier.fillMaxSize().background(Color.White).padding(24.dp)) {
                Text("Welcome back", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                Text("Sign in to CodeFlash", fontSize = 14.sp, color = Color(0xFF6B7280))
                Spacer(Modifier.height(24.dp))
                OutlinedTextField(value = "nour@flash.dev", onValueChange = {},
                    label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(value = "••••••••", onValueChange = {},
                    label = { Text("Password") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(20.dp))
                Button(onClick = {}, modifier = Modifier.fillMaxWidth().height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C5CE7))) {
                    Text("Sign in", fontSize = 16.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("Forgot password?", color = Color(0xFF6C5CE7), fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        """),
        target("pm-stat-tile", 1, Res.string.pm_target_stat_tile, """
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFEEF2FF)).padding(16.dp)) {
                    Text("BUILDS", fontSize = 11.sp, color = Color(0xFF6366F1), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("128", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                    Text("+12 this week", fontSize = 12.sp, color = Color(0xFF6366F1))
                }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFECFDF5)).padding(16.dp)) {
                    Text("TESTS", fontSize = 11.sp, color = Color(0xFF059669), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("96%", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color(0xFF064E3B))
                    Text("passing", fontSize = 12.sp, color = Color(0xFF059669))
                }
            }
        """),
        target("pm-notification", 1, Res.string.pm_target_notification, """
            Row(Modifier.fillMaxWidth().background(Color.White).padding(16.dp)) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFFFFF3E0)),
                    contentAlignment = Alignment.Center) {
                    Text("★", color = Color(0xFFF59E0B), fontSize = 22.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Challenge solved", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827))
                        Text("2m", fontSize = 12.sp, color = Color(0xFF9CA3AF))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("You finished today's problem in 6:42. Streak is now 9 days.",
                        fontSize = 14.sp, color = Color(0xFF4B5563))
                }
            }
        """),
        target("pm-recipe-card", 1, Res.string.pm_target_recipe_card, """
            Column(Modifier.fillMaxWidth().background(Color(0xFFFFFBF2)).padding(20.dp)) {
                Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFFF4A259)), contentAlignment = Alignment.Center) {
                    Text("🍲", fontSize = 54.sp)
                }
                Spacer(Modifier.height(14.dp))
                Text("Lentil soup, Cairo style", fontSize = 21.sp, fontWeight = FontWeight.Bold,
                    color = Color(0xFF3B2F2F))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("⏱ 35 min", fontSize = 13.sp, color = Color(0xFF8A7364))
                    Text("★ 4.8", fontSize = 13.sp, color = Color(0xFF8A7364))
                    Text("Easy", fontSize = 13.sp, color = Color(0xFF8A7364))
                }
                Spacer(Modifier.height(10.dp))
                Text("Red lentils, cumin, and a squeeze of lemon at the end.",
                    fontSize = 14.sp, color = Color(0xFF6B5B4F))
            }
        """),
        target("pm-toggle-panel", 1, Res.string.pm_target_toggle_panel, """
            Column(Modifier.fillMaxWidth().background(Color.White).padding(20.dp)) {
                Text("Notifications", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Match invites", fontSize = 16.sp, color = Color(0xFF111827))
                        Text("When a friend challenges you", fontSize = 13.sp, color = Color(0xFF6B7280))
                    }
                    Switch(checked = true, onCheckedChange = {})
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily reminder", fontSize = 16.sp, color = Color(0xFF111827))
                        Text("One nudge at 9 in the morning", fontSize = 13.sp, color = Color(0xFF6B7280))
                    }
                    Switch(checked = false, onCheckedChange = {})
                }
            }
        """),
        // ---- Medium -----------------------------------------------------------------------------
        target("pm-podcast-episode", 2, Res.string.pm_target_podcast_episode, """
            Column(Modifier.fillMaxSize().background(Color(0xFF101018)).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF00B8A9)),
                        contentAlignment = Alignment.Center) {
                        Text("🎙", fontSize = 30.sp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("THE BUILD LOG", fontSize = 11.sp, color = Color(0xFF00B8A9),
                            fontWeight = FontWeight.Bold)
                        Text("Ep. 42 · Shipping on a phone", color = Color.White, fontSize = 17.sp,
                            fontWeight = FontWeight.Bold)
                        Text("48 min · Mar 12", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text("How a full IDE fits in a pocket, and what breaks first when it does.",
                    color = Color(0xFFD1D5DB), fontSize = 14.sp)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {},
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00B8A9))) {
                        Text("▶  Play")
                    }
                    OutlinedButton(onClick = {}) { Text("Download", color = Color.White) }
                    Text("1.0x", color = Color(0xFF9CA3AF), fontSize = 14.sp)
                }
            }
        """),
        target("pm-flight-card", 2, Res.string.pm_target_flight_card, """
            Column(Modifier.fillMaxWidth().background(Color.White).padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("CAI", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F2A43))
                        Text("Cairo · 09:40", fontSize = 13.sp, color = Color(0xFF6B7280))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("✈", fontSize = 20.sp, color = Color(0xFF2D9CDB))
                        Text("4h 25m · direct", fontSize = 12.sp, color = Color(0xFF6B7280))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("DXB", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F2A43))
                        Text("Dubai · 15:05", fontSize = 13.sp, color = Color(0xFF6B7280))
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFFE5E7EB))
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Economy · 23 kg included", fontSize = 13.sp, color = Color(0xFF4B5563))
                    Text("EGP 8,450", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F2A43))
                }
            }
        """),
        target("pm-chat-bubble", 2, Res.string.pm_target_chat_bubble, """
            Column(Modifier.fillMaxSize().background(Color(0xFFECEFF4)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.align(Alignment.Start).clip(RoundedCornerShape(16.dp))
                    .background(Color.White).padding(12.dp)) {
                    Text("Did the preview match build pass?", fontSize = 15.sp, color = Color(0xFF1F2937))
                }
                Box(Modifier.align(Alignment.End).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF6C5CE7)).padding(12.dp)) {
                    Text("Green. First to 95% wins 🏁", fontSize = 15.sp, color = Color.White)
                }
                Box(Modifier.align(Alignment.Start).clip(RoundedCornerShape(16.dp))
                    .background(Color.White).padding(12.dp)) {
                    Text("Then I am queueing ranked tonight.", fontSize = 15.sp, color = Color(0xFF1F2937))
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Message…", color = Color(0xFF9CA3AF), fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("➤", color = Color(0xFF6C5CE7), fontSize = 18.sp)
                }
            }
        """),
        target("pm-fitness-ring", 2, Res.string.pm_target_fitness_ring, """
            Column(Modifier.fillMaxSize().background(Color(0xFF0B0B10)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("TODAY", color = Color(0xFF9CA3AF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { 0.78f }, modifier = Modifier.size(180.dp),
                        color = Color(0xFF30D158), trackColor = Color(0xFF1F2937), strokeWidth = 16.dp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("7,842", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                        Text("of 10,000 steps", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("5.9 km", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Distance", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("412 kcal", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Energy", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("48 min", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Active", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    }
                }
            }
        """),
        target("pm-product-row", 2, Res.string.pm_target_product_row, """
            Column(Modifier.fillMaxWidth().background(Color.White).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFE8CC)),
                        contentAlignment = Alignment.Center) { Text("🎧", fontSize = 30.sp) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Studio Headphones", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827))
                        Text("★ 4.9 · 2,140 reviews", fontSize = 13.sp, color = Color(0xFF6B7280))
                        Text("EGP 3,299", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0E9F6E))
                    }
                    Button(onClick = {},
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF111827))) {
                        Text("Add")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFE0F2FE)),
                        contentAlignment = Alignment.Center) { Text("⌚", fontSize = 30.sp) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Pulse Watch S2", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827))
                        Text("★ 4.7 · 980 reviews", fontSize = 13.sp, color = Color(0xFF6B7280))
                        Text("EGP 5,750", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0E9F6E))
                    }
                    Button(onClick = {},
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF111827))) {
                        Text("Add")
                    }
                }
            }
        """),
        target("pm-calendar-day", 2, Res.string.pm_target_calendar_day, """
            Column(Modifier.fillMaxWidth().background(Color.White).padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("March 2026", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                    Text("‹  ›", fontSize = 18.sp, color = Color(0xFF6C5CE7))
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("S", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Text("M", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Text("T", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Text("W", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Text("T", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Text("F", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Text("S", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("8", fontSize = 15.sp, color = Color(0xFF374151))
                    Text("9", fontSize = 15.sp, color = Color(0xFF374151))
                    Text("10", fontSize = 15.sp, color = Color(0xFF374151))
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF6C5CE7)),
                        contentAlignment = Alignment.Center) {
                        Text("11", fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Text("12", fontSize = 15.sp, color = Color(0xFF374151))
                    Text("13", fontSize = 15.sp, color = Color(0xFF374151))
                    Text("14", fontSize = 15.sp, color = Color(0xFF374151))
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF6C5CE7)))
                    Spacer(Modifier.width(10.dp))
                    Text("10:00 · Design review with the Flash Team", fontSize = 14.sp, color = Color(0xFF374151))
                }
            }
        """),
        target("pm-wallet-balance", 2, Res.string.pm_target_wallet_balance, """
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF1B1E3B)).padding(22.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("FLASH WALLET", color = Color(0xFFA5B4FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("⚡", fontSize = 18.sp)
                }
                Spacer(Modifier.height(14.dp))
                Text("EGP 12,480.50", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("•••• 4021 · Nour El Din", color = Color(0xFFA5B4FC), fontSize = 13.sp)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {}, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C5CE7))) {
                        Text("Send")
                    }
                    OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                        Text("Top up", color = Color.White)
                    }
                    OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                        Text("History", color = Color.White)
                    }
                }
            }
        """),
        target("pm-photo-grid", 2, Res.string.pm_target_photo_grid, """
            Column(Modifier.fillMaxWidth().background(Color.White).padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Trip to Siwa", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                    Text("24 photos", fontSize = 13.sp, color = Color(0xFF6B7280))
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF4A259)), contentAlignment = Alignment.Center) {
                        Text("🏜", fontSize = 38.sp)
                    }
                    Box(Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2A9D8F)), contentAlignment = Alignment.Center) {
                        Text("🌴", fontSize = 38.sp)
                    }
                    Box(Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF264653)), contentAlignment = Alignment.Center) {
                        Text("🌙", fontSize = 38.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFE9C46A)), contentAlignment = Alignment.Center) {
                        Text("☀", fontSize = 38.sp)
                    }
                    Box(Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF9B5DE5)), contentAlignment = Alignment.Center) {
                        Text("⭐", fontSize = 38.sp)
                    }
                    Box(Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF00BBF9)), contentAlignment = Alignment.Center) {
                        Text("💧", fontSize = 38.sp)
                    }
                }
            }
        """),
        // ---- Hard -------------------------------------------------------------------------------
        target("pm-banking-home", 3, Res.string.pm_target_banking_home, """
            Column(Modifier.fillMaxSize().background(Color(0xFFF7F8FC)).padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Good evening,", fontSize = 13.sp, color = Color(0xFF6B7280))
                        Text("Nour El Din", fontSize = 19.sp, fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827))
                    }
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF6C5CE7)),
                        contentAlignment = Alignment.Center) {
                        Text("N", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF111827)).padding(20.dp)) {
                    Text("TOTAL BALANCE", color = Color(0xFF9CA3AF), fontSize = 11.sp,
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("EGP 48,210", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("+ EGP 2,340 this month", color = Color(0xFF34D399), fontSize = 13.sp)
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Recent activity", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF111827))
                    Text("See all", fontSize = 13.sp, color = Color(0xFF6C5CE7))
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFFEEF2FF)),
                        contentAlignment = Alignment.Center) { Text("🛒", fontSize = 18.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Groceries", fontSize = 15.sp, color = Color(0xFF111827))
                        Text("Today · 18:20", fontSize = 12.sp, color = Color(0xFF9CA3AF))
                    }
                    Text("- EGP 640", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFFECFDF5)),
                        contentAlignment = Alignment.Center) { Text("💼", fontSize = 18.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Salary", fontSize = 15.sp, color = Color(0xFF111827))
                        Text("Yesterday · 09:00", fontSize = 12.sp, color = Color(0xFF9CA3AF))
                    }
                    Text("+ EGP 18,000", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF059669))
                }
            }
        """),
        target("pm-food-delivery", 3, Res.string.pm_target_food_delivery, """
            Column(Modifier.fillMaxSize().background(Color.White).padding(20.dp)) {
                Text("Deliver to", fontSize = 12.sp, color = Color(0xFF9CA3AF))
                Text("12 Tahrir St, Cairo ▾", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = Color(0xFF111827))
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFF3F4F6))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("🔍", fontSize = 16.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Search koshary, pizza, sushi…", color = Color(0xFF9CA3AF), fontSize = 14.sp)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFFF6B35))
                        .padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("All", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFF3F4F6))
                        .padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Egyptian", color = Color(0xFF374151), fontSize = 14.sp)
                    }
                    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFF3F4F6))
                        .padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Pizza", color = Color(0xFF374151), fontSize = 14.sp)
                    }
                    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFF3F4F6))
                        .padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Sushi", color = Color(0xFF374151), fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFFFFB703)), contentAlignment = Alignment.Center) {
                    Text("🍕", fontSize = 56.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Forno Bravo", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                    Text("★ 4.9", fontSize = 14.sp, color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold)
                }
                Text("Wood-fired pizza · 25-35 min · Free delivery", fontSize = 13.sp, color = Color(0xFF6B7280))
            }
        """),
        target("pm-travel-detail", 3, Res.string.pm_target_travel_detail, """
            Column(Modifier.fillMaxSize().background(Color.White)) {
                Box(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF0E7C86)),
                    contentAlignment = Alignment.Center) {
                    Text("🏝", fontSize = 72.sp)
                }
                Column(Modifier.padding(20.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Dahab, South Sinai", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F2A43))
                        Text("♥", fontSize = 22.sp, color = Color(0xFFE84393))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("★ 4.9 · 312 stays · Red Sea coast", fontSize = 13.sp, color = Color(0xFF6B7280))
                    Spacer(Modifier.height(12.dp))
                    Text("Slow mornings, reef dives at the Blue Hole, and cafes that never hurry you.",
                        fontSize = 14.sp, color = Color(0xFF4B5563))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFE0F2FE))
                            .padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text("🤿 Diving", fontSize = 13.sp, color = Color(0xFF075985))
                        }
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFFEF3C7))
                            .padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text("🏖 Beach", fontSize = 13.sp, color = Color(0xFF92400E))
                        }
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFDCFCE7))
                            .padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text("🧘 Calm", fontSize = 13.sp, color = Color(0xFF166534))
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("EGP 1,450", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F2A43))
                            Text("per night", fontSize = 12.sp, color = Color(0xFF9CA3AF))
                        }
                        Button(onClick = {},
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7C86))) {
                            Text("Book now")
                        }
                    }
                }
            }
        """),
        target("pm-news-front", 3, Res.string.pm_target_news_front, """
            Column(Modifier.fillMaxSize().background(Color(0xFFFCFCF9)).padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("THE FLASH POST", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF111111))
                    Text("Tue · Mar 11", fontSize = 12.sp, color = Color(0xFF6B7280))
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = Color(0xFF111111), thickness = 2.dp)
                Spacer(Modifier.height(14.dp))
                Text("TECHNOLOGY", fontSize = 11.sp, color = Color(0xFFD64545), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("A full IDE now fits on the phone in your pocket",
                    fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111111))
                Spacer(Modifier.height(10.dp))
                Text("Developers are building, previewing and racing Compose screens without a laptop in sight.",
                    fontSize = 15.sp, color = Color(0xFF4B5563))
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1B1E3B)), contentAlignment = Alignment.Center) {
                    Text("⚡", fontSize = 52.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("By Nour El Din · 4 min read", fontSize = 12.sp, color = Color(0xFF9CA3AF))
            }
        """),
        target("pm-workout-plan", 3, Res.string.pm_target_workout_plan, """
            Column(Modifier.fillMaxSize().background(Color(0xFF121218)).padding(20.dp)) {
                Text("WEEK 6 · PUSH DAY", color = Color(0xFFFF6B35), fontSize = 12.sp,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Chest & shoulders", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("5 exercises · about 45 minutes", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = true, onCheckedChange = {})
                    Column(Modifier.weight(1f)) {
                        Text("Bench press", color = Color.White, fontSize = 16.sp)
                        Text("4 sets · 8 reps · 60 kg", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    }
                    Text("✓", color = Color(0xFF30D158), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = true, onCheckedChange = {})
                    Column(Modifier.weight(1f)) {
                        Text("Overhead press", color = Color.White, fontSize = 16.sp)
                        Text("3 sets · 10 reps · 30 kg", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    }
                    Text("✓", color = Color(0xFF30D158), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = false, onCheckedChange = {})
                    Column(Modifier.weight(1f)) {
                        Text("Incline fly", color = Color.White, fontSize = 16.sp)
                        Text("3 sets · 12 reps · 14 kg", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    }
                    Text("2/3", color = Color(0xFFFF6B35), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(20.dp))
                LinearProgressIndicator(progress = { 0.62f }, color = Color(0xFFFF6B35),
                    trackColor = Color(0xFF1F2937), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("62% of today's plan done", color = Color(0xFF9CA3AF), fontSize = 12.sp)
            }
        """),
        target("pm-smart-home", 3, Res.string.pm_target_smart_home, """
            Column(Modifier.fillMaxSize().background(Color(0xFF0F172A)).padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Living room", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("3 devices on", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    }
                    Text("24°", color = Color(0xFF38BDF8), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1E293B)).padding(16.dp)) {
                        Text("💡", fontSize = 26.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("Ceiling lights", color = Color.White, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold)
                        Text("On · 80%", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Switch(checked = true, onCheckedChange = {})
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1E293B)).padding(16.dp)) {
                        Text("❄", fontSize = 26.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("Air conditioner", color = Color.White, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold)
                        Text("Cooling · 24°", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Switch(checked = true, onCheckedChange = {})
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1E293B)).padding(16.dp)) {
                        Text("📺", fontSize = 26.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("Television", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Off", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Switch(checked = false, onCheckedChange = {})
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1E293B)).padding(16.dp)) {
                        Text("🔒", fontSize = 26.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("Front door", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Locked", color = Color(0xFF34D399), fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Switch(checked = true, onCheckedChange = {})
                    }
                }
            }
        """),
        target("pm-course-player", 3, Res.string.pm_target_course_player, """
            Column(Modifier.fillMaxSize().background(Color(0xFF111116))) {
                Box(Modifier.fillMaxWidth().height(210.dp).background(Color(0xFF23232E)),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF6C5CE7)),
                            contentAlignment = Alignment.Center) {
                            Text("▶", color = Color.White, fontSize = 26.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("12:40 / 24:05", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    }
                }
                Column(Modifier.padding(20.dp)) {
                    Text("COMPOSE BASICS · LESSON 7", color = Color(0xFFA78BFA), fontSize = 11.sp,
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Layouts that breathe: Row, Column, Box", color = Color.White, fontSize = 20.sp,
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(progress = { 0.53f }, color = Color(0xFF6C5CE7),
                        trackColor = Color(0xFF2A2A35), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("53% of the course complete", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                            Text("Previous", color = Color.White)
                        }
                        Button(onClick = {}, modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C5CE7))) {
                            Text("Next lesson")
                        }
                    }
                }
            }
        """),
        target("pm-checkout", 3, Res.string.pm_target_checkout, """
            Column(Modifier.fillMaxSize().background(Color.White).padding(20.dp)) {
                Text("Checkout", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFE8CC)),
                        contentAlignment = Alignment.Center) { Text("🎧", fontSize = 24.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Studio Headphones", fontSize = 15.sp, color = Color(0xFF111827))
                        Text("Qty 1", fontSize = 12.sp, color = Color(0xFF9CA3AF))
                    }
                    Text("EGP 3,299", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Subtotal", fontSize = 14.sp, color = Color(0xFF6B7280))
                    Text("EGP 3,299", fontSize = 14.sp, color = Color(0xFF374151))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Delivery", fontSize = 14.sp, color = Color(0xFF6B7280))
                    Text("Free", fontSize = 14.sp, color = Color(0xFF059669), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("VAT (14%)", fontSize = 14.sp, color = Color(0xFF6B7280))
                    Text("EGP 462", fontSize = 14.sp, color = Color(0xFF374151))
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFFE5E7EB))
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                    Text("EGP 3,761", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                }
                Spacer(Modifier.height(20.dp))
                Button(onClick = {}, modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E9F6E))) {
                    Text("Pay EGP 3,761", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        """),
    )

    fun byId(id: String): PreviewMatchTarget? = all.firstOrNull { it.id == id }

    fun ofDifficulty(difficulty: Int): List<PreviewMatchTarget> = all.filter { it.difficulty == difficulty }

    /** A local pick for solo practice, avoiding [excludeId] when it can. */
    fun pick(difficulty: Int, excludeId: String? = null): PreviewMatchTarget {
        val pool = ofDifficulty(difficulty).filter { it.id != excludeId }
            .ifEmpty { ofDifficulty(difficulty) }
        return pool[(kotlin.random.Random.nextInt(pool.size))]
    }
}

private const val IMPORTS = """
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
"""

private val STARTER = IMPORTS.trimIndent() + "\n\n" + """
@Preview
@Composable
fun MatchScreen() {
    MaterialTheme {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("Rebuild the target screen here")
        }
    }
}
""".trimIndent()

private fun target(
    id: String,
    difficulty: Int,
    title: StringResource,
    body: String,
): PreviewMatchTarget = PreviewMatchTarget(
    id = id,
    difficulty = difficulty,
    title = title,
    solutionCode = IMPORTS.trimIndent() + "\n\n@Preview\n@Composable\nfun TargetScreen() {\n" +
        "    MaterialTheme {\n" + body.trimIndent().prependIndent("        ") + "\n    }\n}",
)
