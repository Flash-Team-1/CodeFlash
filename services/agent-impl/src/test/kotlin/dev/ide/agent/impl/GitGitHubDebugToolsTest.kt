package dev.ide.agent.impl

import dev.ide.agent.AgentWorkspace
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * B41 tool surface: git/GitHub/debugger tools exist, read ones are not permission-gated, writes are,
 * and each routes its arguments to the workspace unchanged. The host side (real VCS/debugger) is
 * exercised on device; here a recording workspace stands in.
 */
class GitGitHubDebugToolsTest {

    private class Recording : AgentWorkspace by FakeWorkspace() {
        val calls = ArrayList<String>()
        override suspend fun gitStatus(): String = "status".also { calls += "gitStatus" }
        override suspend fun gitDiff(path: String?, staged: Boolean): String =
            "diff".also { calls += "gitDiff:$path:$staged" }
        override suspend fun gitCommit(message: String, paths: List<String>): String =
            "committed".also { calls += "gitCommit:$message:${paths.joinToString(",")}" }
        override suspend fun gitBranches(): String = "branches".also { calls += "gitBranches" }
        override suspend fun gitCreateBranch(name: String, checkout: Boolean): String =
            "created".also { calls += "gitCreateBranch:$name:$checkout" }
        override suspend fun gitCheckoutBranch(name: String): String =
            "switched".also { calls += "gitCheckoutBranch:$name" }
        override suspend fun githubIssues(state: String): String =
            "issues".also { calls += "githubIssues:$state" }
        override suspend fun githubIssue(number: Int): String =
            "issue".also { calls += "githubIssue:$number" }
        override suspend fun githubCreateIssue(title: String, body: String): String =
            "opened".also { calls += "githubCreateIssue:$title:$body" }
        override suspend fun githubPullRequests(): String = "prs".also { calls += "githubPullRequests" }
        override suspend fun githubCreatePullRequest(title: String, body: String, base: String?): String =
            "pr".also { calls += "githubCreatePullRequest:$title:$body:$base" }
        override suspend fun debugRun(module: String?, breakpoints: List<String>, stdin: String): String =
            "paused".also { calls += "debugRun:$module:${breakpoints.joinToString(",")}:$stdin" }
        override suspend fun debugControl(action: String): String =
            "drove".also { calls += "debugControl:$action" }
    }

    private fun run(ws: Recording, name: String, json: String): String {
        val tool = builtinTools(ws).single { it.spec.name == name }
        return runBlocking { tool.execute(JsonToolArgs(parseArgsObject(json))) }.content
    }

    @Test
    fun `read tools are ungated and write tools are gated`() {
        val tools = builtinTools(Recording()).associateBy { it.spec.name }
        for (name in listOf(
            "git_status", "git_diff", "git_branches",
            "github_issues", "github_issue", "github_pull_requests", "debug_inspect",
        )) {
            assertFalse(tools.getValue(name).mutating, "$name must be read-only")
        }
        for (name in listOf(
            "git_commit", "git_create_branch", "git_checkout_branch",
            "github_create_issue", "github_create_pull_request",
            "debug_run", "debug_step", "debug_continue", "debug_pause", "debug_detach",
        )) {
            assertTrue(tools.getValue(name).mutating, "$name must be permission-gated")
        }
    }

    @Test
    fun `git and github tools route their arguments`() {
        val ws = Recording()
        run(ws, "git_status", "{}")
        run(ws, "git_diff", """{"path":"src/Main.java","staged":true}""")
        run(ws, "git_commit", """{"message":"fix it","paths":["src/Main.java","README.md"]}""")
        run(ws, "git_branches", "{}")
        run(ws, "git_create_branch", """{"name":"feature"}""")
        run(ws, "git_checkout_branch", """{"name":"main"}""")
        run(ws, "github_issues", """{"state":"closed"}""")
        run(ws, "github_issue", """{"number":7}""")
        run(ws, "github_create_issue", """{"title":"Bug","body":"details"}""")
        run(ws, "github_pull_requests", "{}")
        run(ws, "github_create_pull_request", """{"title":"Fix","body":"why"}""")
        assertEquals(
            listOf(
                "gitStatus",
                "gitDiff:src/Main.java:true",
                "gitCommit:fix it:src/Main.java,README.md",
                "gitBranches",
                "gitCreateBranch:feature:true",
                "gitCheckoutBranch:main",
                "githubIssues:closed",
                "githubIssue:7",
                "githubCreateIssue:Bug:details",
                "githubPullRequests",
                "githubCreatePullRequest:Fix:why:null",
            ),
            ws.calls,
        )
    }

    @Test
    fun `debugger tools route breakpoints and steps`() {
        val ws = Recording()
        run(ws, "debug_run", """{"module":"app","breakpoints":["src/Main.java:12"]}""")
        run(ws, "debug_step", """{"mode":"into"}""")
        run(ws, "debug_continue", "{}")
        run(ws, "debug_inspect", "{}")
        run(ws, "debug_detach", "{}")
        assertEquals(
            listOf(
                "debugRun:app:src/Main.java:12:",
                "debugControl:step_into",
                "debugControl:continue",
                "debugControl:inspect",
                "debugControl:detach",
            ),
            ws.calls,
        )
    }
}
