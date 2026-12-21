@AGENTS.md

# Claude Code notes

Shared rules live in AGENTS.md (imported above). This file holds only Claude Code-specific notes.

- For changes touching more than 3 files, start in plan mode (Shift+Tab)
- Add a business module with /new-crud-module <module>
- Path rules in .claude/rules/ only point to the right doc in docs/; the rules themselves live in docs/
- After writing code, hand it to the code-reviewer subagent; write the unit tests of business logic yourself (see Code rules in AGENTS.md)
- Look up Spring, Hibernate and frontend library APIs with Context7 instead of writing them from memory
