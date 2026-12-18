package com.lamsa.agent.core

import com.lamsa.agent.coding.ArtifactManager
import com.lamsa.agent.coding.DiffEngine
import com.lamsa.agent.coding.GitEngine
import com.lamsa.agent.coding.PendingDiff
import com.lamsa.agent.coding.SandboxTerminal
import com.lamsa.agent.coding.TaskQueueManager
import com.lamsa.agent.coding.TaskStatus
import com.lamsa.agent.coding.WorkspaceException
import com.lamsa.agent.coding.WorkspaceManager
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.risk.RiskCategory
import kotlinx.serialization.json.JsonObject

/**
 * Bundles Lamsa's local-first coding capabilities for injection into [ToolExecutor] / [ToolRegistry].
 */
class CodingAccess(
    val workspace: WorkspaceManager,
    val terminal: SandboxTerminal,
    val git: GitEngine,
    val taskQueue: TaskQueueManager,
    val artifacts: ArtifactManager,
    val onPendingDiff: (PendingDiff) -> Unit = {},
    val onBeforeModify: ((java.io.File, String) -> Unit)? = null,
)

/**
 * Native Android AI coding-agent tools: workspace browsing/editing, unified diff proposals,
 * sandboxed terminal execution, Git operations, task queue updates, and ZIP artifact building.
 */
internal class CodingModule(
    private val coding: CodingAccess,
    private val gate: UserGate,
) : ToolModule {
    override val specs: List<ToolSpec> get() = SPECS

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult = try {
        when (name) {
            "workspace_projects" -> {
                val list = coding.workspace.listProjects()
                if (list.isEmpty()) ok("(no projects yet)")
                else ok(list.joinToString("\n") { "${it.id} (${it.fileCount} files)" })
            }
            "workspace_create_project" -> {
                val id = args.requireStr("name")
                val template = args.str("template") ?: "kotlin"
                val proj = coding.workspace.createProject(id, template)
                ok("Created project '${proj.id}' (${proj.fileCount} files)")
            }
            "workspace_list" -> {
                val project = args.requireStr("project")
                val dir = args.str("dir") ?: ""
                val recursive = args.bool("recursive") ?: false
                val entries = coding.workspace.listFiles(project, dir, recursive)
                if (entries.isEmpty()) ok("(empty)")
                else ok(entries.joinToString("\n") { if (it.isDirectory) "${it.relativePath}/" else "${it.relativePath} (${it.sizeBytes}B)" })
            }
            "workspace_read" -> {
                val project = args.requireStr("project")
                val path = args.requireStr("path")
                ok(coding.workspace.readForModel(project, path))
            }
            "workspace_write" -> {
                val project = args.requireStr("project")
                val path = args.requireStr("path")
                val content = args.requireStr("content")
                val existing = runCatching { coding.workspace.readFile(project, path) }.getOrDefault("")
                val pending = DiffEngine.createPending(project, path, existing, content)
                coding.onPendingDiff(pending)
                val summary = "Write $project/$path (+${pending.additions} -${pending.deletions} lines)"
                if (!gate.confirm(RiskCategory.CHANGE, summary)) {
                    ok("DECLINED by user (diff saved to review queue as ${pending.id})")
                } else {
                    val target = coding.workspace.resolveInProject(project, path)
                    coding.onBeforeModify?.invoke(target, "$project/$path")
                    coding.workspace.writeFile(project, path, content)
                    ok("Wrote $project/$path (+${pending.additions} -${pending.deletions} lines)")
                }
            }
            "workspace_search" -> {
                val project = args.requireStr("project")
                val query = args.requireStr("query")
                val hits = coding.workspace.searchText(project, query)
                if (hits.isEmpty()) ok("no matches")
                else ok(hits.joinToString("\n") { "${it.relativePath}:${it.lineNumber}: ${it.lineText}" })
            }
            "terminal_run" -> {
                val project = args.requireStr("project")
                val command = args.requireStr("command")
                val dir = coding.workspace.resolveInProject(project)
                when (val policy = coding.terminal.evaluateCommand(command)) {
                    is SandboxTerminal.PolicyCheck.Blocked -> fail(policy.reason)
                    is SandboxTerminal.PolicyCheck.NeedsConfirmation -> {
                        if (!gate.confirm(RiskCategory.SECURITY, "Run command in $project: $command (${policy.reason})")) {
                            ok("DECLINED by user")
                        } else {
                            val res = coding.terminal.execute(dir, command)
                            val body = res.output.ifBlank { "(no output)" }
                            ok("exit=${res.exitCode} timedOut=${res.timedOut} cancelled=${res.cancelled} (${res.durationMs}ms)\nstdout:\n${res.stdout}\nstderr:\n${res.stderr}")
                        }
                    }
                    SandboxTerminal.PolicyCheck.Allowed -> {
                        val res = coding.terminal.execute(dir, command)
                        val body = res.output.ifBlank { "(no output)" }
                        ok("exit=${res.exitCode} timedOut=${res.timedOut} cancelled=${res.cancelled} (${res.durationMs}ms)\nstdout:\n${res.stdout}\nstderr:\n${res.stderr}")
                    }
                }
            }
            "git_status" -> {
                val project = args.requireStr("project")
                val dir = coding.workspace.resolveInProject(project)
                val s = coding.git.status(dir)
                ok("branch=${s.branch} initialized=${s.initialized} nativeGit=${s.usingNativeGit}\nchanged:\n${s.changedFiles.joinToString("\n").ifBlank { "(clean)" }}")
            }
            "git_diff" -> {
                val project = args.requireStr("project")
                val dir = coding.workspace.resolveInProject(project)
                ok(coding.git.diff(dir))
            }
            "git_commit" -> {
                val project = args.requireStr("project")
                val message = args.requireStr("message")
                val dir = coding.workspace.resolveInProject(project)
                if (!gate.confirm(RiskCategory.CHANGE, "Commit changes in $project: $message")) {
                    ok("DECLINED by user")
                } else {
                    ok(coding.git.commit(dir, message))
                }
            }
            "task_queue_update" -> {
                val title = args.requireStr("title")
                val statusStr = args.str("status") ?: "QUEUED"
                val project = args.str("project") ?: ""
                val note = args.str("note") ?: ""
                val status = runCatching { TaskStatus.valueOf(statusStr.uppercase()) }.getOrDefault(TaskStatus.QUEUED)
                val task = coding.taskQueue.enqueue(title, note, project)
                if (status != TaskStatus.QUEUED) {
                    coding.taskQueue.updateStatus(task.id, status, note)
                }
                ok("Task ${task.id} (${task.title}) -> $status")
            }
            "artifact_build_zip" -> {
                val project = args.requireStr("project")
                val rec = coding.artifacts.buildProjectZip(project)
                ok("Built ${rec.name} (${rec.sizeBytes} bytes, sha256=${rec.sha256})")
            }
            else -> fail("unknown coding tool $name")
        }
    } catch (e: WorkspaceException) {
        fail(e.message ?: "workspace error")
    } catch (e: IllegalArgumentException) {
        fail("invalid arguments: ${e.message}")
    }

    private fun ok(output: String) = ToolResult(output, null, null, null)
    private fun fail(reason: String) = ToolResult("ERROR: $reason", null, null, null)

    companion object {
        val SPECS: List<ToolSpec> = listOf(
            ToolSpec("workspace_projects", "List coding projects in the local Lamsa workspace.", schema()),
            ToolSpec(
                "workspace_create_project",
                "Create a new local coding project.",
                schema(
                    required = listOf("name"),
                    props = mapOf(
                        "name" to prop("string", "Project folder name."),
                        "template" to prop("string", "Template: kotlin, python, or empty."),
                    ),
                ),
            ),
            ToolSpec(
                "workspace_list",
                "List files in a coding project.",
                schema(
                    required = listOf("project"),
                    props = mapOf(
                        "project" to prop("string", "Project id."),
                        "dir" to prop("string", "Optional relative subdirectory."),
                        "recursive" to prop("boolean", "List recursively (default false)."),
                    ),
                ),
            ),
            ToolSpec(
                "workspace_read",
                "Read a file from a coding project (isolated for safety).",
                schema(
                    required = listOf("project", "path"),
                    props = mapOf(
                        "project" to prop("string", "Project id."),
                        "path" to prop("string", "Relative file path."),
                    ),
                ),
            ),
            ToolSpec(
                "workspace_write",
                "Propose and write a file in a coding project with diff preview and user confirmation.",
                schema(
                    required = listOf("project", "path", "content"),
                    props = mapOf(
                        "project" to prop("string", "Project id."),
                        "path" to prop("string", "Relative file path."),
                        "content" to prop("string", "Full file content."),
                    ),
                ),
            ),
            ToolSpec(
                "workspace_search",
                "Search text across files in a coding project.",
                schema(
                    required = listOf("project", "query"),
                    props = mapOf(
                        "project" to prop("string", "Project id."),
                        "query" to prop("string", "Search query."),
                    ),
                ),
            ),
            ToolSpec(
                "terminal_run",
                "Run a sandboxed command inside a coding project directory.",
                schema(
                    required = listOf("project", "command"),
                    props = mapOf(
                        "project" to prop("string", "Project id."),
                        "command" to prop("string", "Shell command to run."),
                    ),
                ),
            ),
            ToolSpec(
                "git_status",
                "Check Git branch and changed files in a project.",
                schema(required = listOf("project"), props = mapOf("project" to prop("string", "Project id."))),
            ),
            ToolSpec(
                "git_diff",
                "View unified diff of uncommitted changes in a project.",
                schema(required = listOf("project"), props = mapOf("project" to prop("string", "Project id."))),
            ),
            ToolSpec(
                "git_commit",
                "Commit changes in a project (asks user confirmation).",
                schema(
                    required = listOf("project", "message"),
                    props = mapOf(
                        "project" to prop("string", "Project id."),
                        "message" to prop("string", "Commit message."),
                    ),
                ),
            ),
            ToolSpec(
                "task_queue_update",
                "Add or update a task in the persistent coding task queue.",
                schema(
                    required = listOf("title"),
                    props = mapOf(
                        "title" to prop("string", "Task title."),
                        "status" to prop("string", "QUEUED, RUNNING, AWAITING_APPROVAL, PAUSED, COMPLETED, or FAILED."),
                        "project" to prop("string", "Optional project id."),
                        "note" to prop("string", "Progress note."),
                    ),
                ),
            ),
            ToolSpec(
                "artifact_build_zip",
                "Package a coding project into a downloadable ZIP artifact with SHA-256 checksum.",
                schema(required = listOf("project"), props = mapOf("project" to prop("string", "Project id."))),
            ),
        )
    }
}
