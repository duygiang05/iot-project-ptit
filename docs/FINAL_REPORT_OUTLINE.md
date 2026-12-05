# Final report outline — six chapters

The current evidence-backed starting text is in `FINAL_REPORT_DRAFT.md`. Adapt it to the instructor's required format; keep unmeasured hardware/cloud items explicitly untested.

Target length is roughly 40–50 pages if the course format permits; follow the instructor's actual rules. Replace every `TBD` with measured evidence before submission.

1. **Introduction (about 4 pages):** project objective, group 14.1 scope, midterm baseline, remaining problems, safe prototype limits.
2. **Technical foundation (about 7–9 pages):** ESP32/sensors, GNSS quality, MQTT QoS/application ACK, Android Capacitor, Spring/PostgreSQL, FCM, geofence and security. Cite primary documentation with versions and access dates.
3. **Analysis and design (about 10–12 pages):** users/roles, requirements, V5 contract, component/deployment diagrams, SOS/ACK sequence, location/geofence states, data model, threat and privacy review.
4. **Implementation (about 10–13 pages):** retained midterm modules, incremental backend/simulator/app/firmware changes, config, migration, mock adapters and real-hardware integration only if done.
5. **Experiments and evaluation (about 8–10 pages):** test matrix, actual logs, failure cases, GNSS/network/SOS/FCM/voice metrics when measured; clear simulated versus physical results. Present methods, sample sizes, clocks and uncertainty. No invented numbers.
6. **Conclusion (about 2 pages):** verified contributions, gaps and next steps for board, voice, LTE, Firebase and independent server.

Useful figures: architecture and sequence from `ARCHITECTURE_V5.md`, field map from `DATA_MODEL_V5.md`, safe hardware block diagram, app screenshots after UI test, measured plots. Put long code and detailed logs in an appendix, redact private values. Use `REUSE_MATRIX.md` for the inheritance discussion and `IMPLEMENTATION_STATUS.md` for evidence status.
