# CI Failure and Fix Demonstration

This document describes how the team demonstrates that GitHub Actions CI ([.github/workflows/ci.yml](../.github/workflows/ci.yml)) catches regressions automatically before code can be merged into `develop` or `main`.

## Demonstration Steps
1. **Create a demonstration branch from `develop`:**
   ```bash
   git checkout develop && git pull
   git checkout -b test/ci-failure-demo
   ```
2. **Introduce a deliberate regression:**
   In `SalaryScoreStrategy`, widen `DECAY_RANGE` from `0.30` to `0.50` and commit it (`test: demonstrate CI failure by widening salary decay to 50%`).
3. **Push and open a PR into `develop`:**
   - GitHub Actions triggers `CI / Build, test and coverage`.
   - `ScoreStrategiesTest#salaryStrategyHandlesExactBoundaryDecayAndNoMinimum` fails because:
     - At 15% below minimum salary (`8500` vs `10000`), `score()` returns `0.70` instead of the expected `0.50`.
     - At 30% below minimum salary (`7000` vs `10000`), `score()` returns `0.40` instead of `0.00`.
   - Branch protection blocks merging the PR while the required check is red.
4. **Capture screenshot of the failing check** on the PR page and in the GitHub Actions run log.
5. **Fix the regression:**
   Restore `SalaryScoreStrategy.DECAY_RANGE = 0.30` in a `fix: restore 30% salary decay range` commit and push.
6. **Verify green CI and merge:**
   `CI / Build, test and coverage` passes, test and JaCoCo artifacts are uploaded, and the PR can be approved and merged into `develop`.

## Screenshots
<!-- Add screenshots of:
1. Failing CI check on ScoreStrategiesTest in the PR
2. Passing CI check after the fix commit
-->
