# Contributing

The [organization guide](https://github.com/Dev-Forge-Regime/.github/blob/main/CONTRIBUTING.md) applies. In this repository:

- Branch from `origin/dev` and open pull requests against `dev`. `main` changes only by promotion. Merge instead of rebasing or force pushing.
- MES uses its own database only, never FlowMat's. Tests use throwaway containers.
- A migration that reached `main` is not edited; add a new one.
- **No stock ledger and no accounting here** (FlowMat ADR-079 decisions 3 and 5). Inputs and outputs are production records only.
- One live copy of a feature: plan a move from FlowMat before copying its code.
- Coverage stays at or above 45 % of lines and 30 % of branches. Do not switch off checks or delete assertions to pass.
- Never commit `.env` or secrets.
