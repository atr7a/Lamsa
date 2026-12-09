package com.lamsa.agent.app

/**
 * U3 agent modes. [PLAN] keeps the run read-only: every tool outside ToolExecutor.PLAN_READ_ONLY is
 * refused before it runs, so the agent can only look, read and plan. [BUILD] is the full agent.
 */
enum class AgentMode { PLAN, BUILD }
