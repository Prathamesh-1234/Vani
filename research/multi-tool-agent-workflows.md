# Multi-tool assistance on a 6 GB Android phone

## Product decision

A person asking for the time and a calculation should hear both answers in one turn. Use dedicated native tools for requests Vani can recognize. A coordinator can dispatch independent clauses to specialists and assemble their answers. Reserve local model inference for language tasks that need it. Measure whether adding a model-driven planner improves completion on the Galaxy M35 before enabling it by default. Anthropic distinguishes predefined workflows from model-directed agents and reports that added autonomy can increase latency and cost. Their experience does not establish performance on this handset. [Building effective agents](https://www.anthropic.com/research/building-effective-agents)

## Boundaries for tool use

- Keep independent reads separate from dependent steps. For “calculate my share and save it,” the save needs the actual calculated value and the user's normal save confirmation. If Vani cannot resolve a dependency, surface it before acting. Use a bounded number of calls and recheck the master switch before each dispatch. These are Vani design choices informed by the workflow patterns. [Building effective agents](https://www.anthropic.com/research/building-effective-agents)
- Report the outcome of each step. For a contact picker, verify that a contact came back. For a calendar editor opened without a completion contract, say the draft opened. Register result handlers across activity recreation. Android documents the return contract and lifecycle obligations. [Android activity results](https://developer.android.com/training/basics/intents/result)
- A memory search result is user content. Showing a saved note containing an instruction should never enqueue a second tool. Require a fresh explicit request and the existing per-action confirmation for changes to user data. Specialist tools should receive only the arguments for their step. These are proposed local safeguards.

## Release evidence

Use the same requests against the single-tool baseline and the coordinator. Record time to first audible answer, total latency, local inference calls, and peak memory on the M35. Test two independent questions, a failed second tool, a dependency, a denied permission, pausing between steps and an external picker canceled by the user. Count each task complete only when every requested outcome can be verified. Repeat each critical scenario and report the number of successful runs. The τ-bench authors compare terminal database state to the requested goal and measure consistency across repeated trials. Their benchmark covers service domains, so these Android measurements must be collected separately. [τ-bench paper](https://arxiv.org/abs/2406.12045)
