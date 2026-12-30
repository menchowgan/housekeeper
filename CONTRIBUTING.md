# Contributing to Housekeeper

[Project overview](README.md) · [Architecture](docs/architecture.md) · [Plugin development](docs/plugins.md)

## Reproduce the behavior

Describe the page, steps, expected result and actual result. For speech issues include the browser, language and whether you used HTTPS or localhost. Use sample data for screenshots. Remove credentials, household details, session identifiers and private conversations from reports.

## Develop locally

Start an isolated development stack with `./stack dev`. Visit http://127.0.0.1:15173 and register a test account. Frontend source changes reload automatically. Rebuild with the same command after backend or dependency changes. See [deployment](docs/deployment.md) for other workflows.

## Check a change

For backend changes, follow the [backend development standards and review checklist (中文)](docs/backend-development.md).

Run the checks that cover your edits from the repository root. For native builds use Node.js 24, npm, JDK 21 and Maven 3.9 or later.

```sh
(cd frontend && npm ci && npm run build)
(cd backend && mvn test)
git diff --check
```

- Add a regression test for changed backend behavior. Use isolated test data. For live pgvector coverage see [memory tests](docs/ai-memory.md).
- For interface changes, check narrow and wide screens, keyboard access, light and dark themes, and the Chinese, English and French labels.
- For documentation, verify relative links and update the three project pages or user guides when the change affects them.

## Open a pull request

Summarize the user-visible change, tests run and any migration steps. Attach screenshots for UI changes. Keep unrelated formatting and generated secrets out of the diff.
