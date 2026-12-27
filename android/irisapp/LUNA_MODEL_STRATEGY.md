# Luna Model Strategy

Status: architecture direction (not a claim that model training or Android integration is complete)

## Product decision

Luna is intended to become an independently developed, offline-first assistant with a model roadmap designed around her requirements. The project should own the assistant architecture, data pipeline, evaluation suite, persona, memory, learning policy, tool runtime, and eventually its foundation model.

Do not confuse "Luna owns her intelligence system" with "the first release must pretrain a competitive large language model from random initialization." Those are different milestones. A small original model is a useful research milestone; it is not a credible substitute for a capable multilingual production model yet.

## Non-negotiable product constraints

- Inference must run locally on the Android device after installation. No cloud LLM/API and no silent network fallback.
- English and Korean are first-class languages, including natural code-switching. Do not infer quality from a model's language-support list; measure it with the Luna bilingual benchmark.
- The original Luna character, personality, and voice identity are product-owned assets and behavior specifications.
- Everyday learning may update consented local memory and retrieval indexes automatically.
- Permanent model-weight, adapter, tokenizer, core-persona, or safety-policy changes require explicit owner approval after evaluation.
- General knowledge can be learned from any participant. Personal memories must be consented, isolated by person, reviewable, correctable, and deletable. Never turn private details into shared knowledge.
- No covert recording. Microphone/camera use must be visible and explicitly initiated. Raw media is not retained by default.
- No claims of consciousness or human feelings.

## Target architecture

Separate the system into replaceable, testable layers:

1. **Foundation model runtime** — local quantized LLM, prompt assembly, decoding, context management, cancellation, and resource limits.
2. **Luna identity layer** — stable character specification, tone, bilingual behavior, dialogue policies, and expressive state. Keep this separate from foundation weights initially.
3. **Memory and retrieval** — encrypted local store for episodic, semantic, and user-approved profile memories; provenance, confidence, timestamps, retention, and consent metadata; local retrieval.
4. **Learning pipeline** — capture eligible feedback and general knowledge, filter private data, deduplicate, score evidence, and propose memory updates. Never train directly on every raw conversation turn.
5. **Agent and skills runtime** — native Android capabilities behind typed tools, permission checks, user confirmation for consequential actions, and auditable results.
6. **Perception and voice** — separately replaceable local speech recognition, speech synthesis, OCR, and vision components. Do not force all modalities into one LLM.
7. **Safety and privacy guardian** — enforce data boundaries before memory writes, retrieval, tool execution, and training-data export.
8. **Evaluation and release gate** — bilingual quality, factuality, tool correctness, privacy isolation, safety, latency, memory, battery, and regression tests.

## Model roadmap

### Phase 0 — establish a trustworthy baseline

- Keep a replaceable open-weight model as a temporary foundation while Luna's own layers are built.
- Audit model license, provenance, tokenizer, runtime compatibility, Korean/English quality, context length, and redistribution requirements before adoption.
- Compare candidates using the fixed bilingual benchmark; measure on the actual target phone rather than relying on parameter count or vendor claims.
- Treat the current Qwen3 0.6B LiteRT-LM integration as a baseline candidate, not a final model decision.
- Keep model acquisition separate from inference. If the product requirement is truly offline from first launch, the model must ship in the install package or an explicitly offline installation bundle. A first-run download does not satisfy that requirement.

### Phase 1 — make the assistant distinctly Luna

- Build the Luna identity, memory, tool-use, and guarded-learning layers independently of the chosen base model.
- Create high-quality, licensed or consented English/Korean training and evaluation examples.
- Use parameter-efficient fine-tuning (such as LoRA) only where supported by the selected model and training stack.
- Evaluate adapter candidates against the unchanged baseline; require owner approval before activation and retain rollback capability.
- Do not assume an adapter trained on a workstation can be applied to every mobile runtime or quantization format; verify conversion and runtime compatibility.

### Phase 2 — train a small original Luna model

- Build a reproducible tokenizer and data pipeline for English and Korean, including code-switching and appropriate normalization.
- Train a small decoder-only transformer from random initialization as a research model. Start with a modest parameter budget that available hardware can train and evaluate; select the exact size only after measuring compute, memory, and data.
- Track data provenance, licenses, deduplication, contamination, quality, and privacy filtering.
- Evaluate next-token training, instruction following, bilingual conversation, reasoning limits, tool formatting, safety, and catastrophic forgetting.
- Publish internal checkpoints and experiment metadata with versioning. Do not present this small research model as production-capable until it passes the same release gates.

### Phase 3 — scale only when evidence supports it

- Increase model size and training budget only when the smaller model demonstrates measurable gains and the project has sufficient lawful data, compute, evaluation coverage, and maintenance capacity.
- Compare continued pretraining, supervised fine-tuning, preference optimization, and distillation as separate experiments.
- Keep a capable mobile inference path; training and deployment are separate workloads. A development workstation may train models, while the phone runs a quantized model. Training need not use cloud inference.
- If all training must also be offline, acquire datasets and tooling through a controlled process first, then run the training pipeline on owned hardware without network access.

## Learning policy

**Automatic, bounded learning**
- Save eligible general facts and explicit feedback to a candidate knowledge store.
- Record source, confidence, time, and scope; resolve contradictions rather than silently treating every statement as truth.
- Keep each person's private profile separate. A participant's personal information is not available to other participants.
- Allow users to inspect, correct, and delete their personal memories.
- Do not automatically alter base weights, adapters, tokenizer, core persona, or safety rules.

**Owner-approved deep learning**
- Build a privacy-filtered, licensed/consented training dataset.
- Generate a candidate adapter or model version offline.
- Run bilingual, privacy, safety, tool-use, and regression evaluations.
- Show a change report and require explicit owner approval.
- Activate versioned artifacts with rollback to the last approved version.

## Release gates

A model is not ready for Android release until it passes:

- English, Korean, and mixed-language benchmark thresholds.
- Real-device latency, memory, thermal, battery, and long-session tests.
- Tool-use correctness and confirmation/permission tests.
- Cross-person memory isolation and deletion tests.
- Offline network-observation tests proving no inference requests leave the device.
- License and redistribution review.
- Upgrade, corruption recovery, and rollback tests.

## Immediate implementation sequence

1. Keep the existing bilingual benchmark as the comparison gate.
2. Add model/adapter version metadata and a model-provider interface so the runtime is replaceable.
3. Specify the local memory schema and privacy boundaries before enabling social learning.
4. Implement candidate learning records and an approval workflow; do not train from live chats.
5. Add reproducible training/evaluation scripts outside the Android app.
6. Prototype the small from-scratch Luna model only after data and compute feasibility are documented.
7. Integrate only artifacts that pass the release gates.

## Honest status

This document records the agreed direction. It does not mean an original foundation model has been trained, a LoRA adapter exists, the Android app is fully offline from first installation, or the current phone has been benchmarked. Each of those requires separate implementation and test evidence.
