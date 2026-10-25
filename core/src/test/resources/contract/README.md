Example bodies, in two groups.

From the Backend (branch `dhruv` @ `903c500`, its `app/schemas.py` examples and `packs/`), for the
five calls the Backend has: `enroll_request`, `enroll_response`, `care_plan_response`,
`push_token_request`, `responses_request`, `response_saved`, `doses_request`, `doses_saved`,
`error_detail`, and `error_validation`. `care_plan_response_live` is a real answer, captured from the
Backend's own code on 2026-10-25. `care_plan_response_app_sync` is a real answer from the Backend's
`app-sync` branch (2026-10-25), with a care team, an appointment, `prescribed_by` and `updated_at` on
each medicine, and `settings` with `settings.watch`. The Backend wins where it and the contract differ. Fields the
Backend does not read yet (`client_id`, `status`, `trigger`, and others) are sent as extras; FastAPI
ignores them.

From the Mednova Android contract (version 1), for the twelve calls the Backend does not have yet,
and for the care plan as the app keeps it (`care_plan`, the shape `BackendPlan` produces).
Placeholders that are not valid JSON in the contract were filled in: comments were removed, "same as
endpoint 2" was replaced by the endpoint 2 example, and "the full pack JSON" by the example pack from
the Mednova GCP architecture page.
