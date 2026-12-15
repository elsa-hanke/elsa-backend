# ELSA-1325: Tekstissä olevan linkin muutos

Issue: https://netum.atlassian.net/browse/ELSA-1325
Branch: feature/ELSA-1325-feedback-survey-link
Base: origin/main at dbfa55f2460ed2932bd9e9e2cb887ded0af204f5

## Problem and scope

The graduation request currently links to the previous national feedback
questionnaire. Update that link to the replacement Webropol questionnaire
provided by the issue. The new form is intended for use from 2027-01-01.
Keep the existing Finnish link text, checkbox behavior, and new-tab behavior;
no backend changes are needed.

## Acceptance criteria and validation

| Criterion | Implementation | Validation |
| --- | --- | --- |
| The national feedback questionnaire link in the graduation request points to `https://link.webropol.com/s/valmistuvienpalautekysely`. | Replace the existing `href` in `frontend/src/views/valmistumispyynnot/erikoistuja/valmistumispyynto.vue`. | Manual case: open a graduation request and verify the link target and that it opens in a new tab. |
| The questionnaire checkbox and its displayed text continue to work unchanged. | Preserve the existing label and checkbox markup. | Manual case: verify the checkbox remains selectable and displays the existing text. |

## Approach

Change only the link target in the graduation request view, removing the old
URL (which also contains trailing whitespace). No material implementation
risks are expected; availability of the external Webropol form is outside the
repository's control.

## Manual test case

**Setup:** Sign in as a specialist trainee and open the graduation request form.

**Action:** Follow the link beside the national feedback questionnaire checkbox,
then select and clear the checkbox.

**Expected:** The link opens `https://link.webropol.com/s/valmistuvienpalautekysely`
in a new tab; the existing Finnish text is shown and the checkbox remains
selectable.

## Checklist

- [x] Obtain explicit user approval of this completed plan before implementation.
- [x] Implement the acceptance criteria.
- [x] Obtain explicit user approval of the implementation before writing tests.
- [x] Write or update test cases for new and changed behavior.
- [x] Obtain explicit user approval of the test cases before validation.
- [x] Run required checks and review the diff.
- [ ] Commit, push, and verify the PR/MR.
- [ ] Verify the implementation comment on the issue.

## Validation results

- `cd frontend && PATH="$HOME/.nvm/versions/node/v16.20.2/bin:$PATH" yarn test:unit` — passed: 21 suites, 170 tests.
- `cd frontend && PATH="$HOME/.nvm/versions/node/v16.20.2/bin:$PATH" yarn lint` — passed: no lint errors.
- `cd frontend && PATH="$HOME/.nvm/versions/node/v16.20.2/bin:$PATH" yarn build` — passed; emitted existing Browserslist, unrelated lint, dependency CSS, and bundle-size warnings.
- Manual browser case — not run: no authenticated browser environment was available.

Dependencies were installed with `cd frontend && PATH="$HOME/.nvm/versions/node/v16.20.2/bin:$PATH" yarn install --frozen-lockfile`; Node 16 matches the CI workflow. The initial attempt under Node 26 failed because a locked dependency does not support that engine.

## Discoveries and blockers

The Jira issue is in the `ELSA` service-desk project and is already assigned to
the authenticated user. It was transitioned to `Työ käynnissä` (In Progress).
The repository's issue-tracker note names project `ELSAINSI`, but the supplied
issue key resolves successfully to `ELSA-1325`.
