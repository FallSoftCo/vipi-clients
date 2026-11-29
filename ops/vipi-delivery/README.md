# Split delivery on the shared production host

Use the pinned `fallsoft-production` SSH route. This runbook is for the November 29 transition from port 26448. Review the current route, database revision, workload ownership, caller inventory, resource availability, and original work before applying it. The operator refuses a changed predecessor.

The HTTP role on 26451 owns the original direct, group, and media methods. The foreground role on 26452 owns `GET /v1/events`, supports the existing hint contract, and offers the new stream only after client negotiation. Both roles use the same PostgreSQL inbox and feature-admission authority. Group submissions remain HTTP. The legacy APK and IPA continue to fetch and acknowledge envelopes in their existing format. Account, store, push, and cleanup services retain their own routes and duties.

## Rehearsal and release

1. Run `backend/qa/group_fanout.py` with a fresh PostgreSQL cluster, a private Unix socket and the packaged runtime dependencies. The fixture command under `group-fixture.sh` uses a private loopback network namespace and never connects to the live database. Retain the group, envelope, connection and latency counts.
2. Prepare a new root-only staging directory with `transition.py`, `split.py`, and a `source/vipi` directory extracted from the tested Git commit. Record the Git object and file hashes. Do not include credentials or a production environment file.
3. Run `python3 -B transition.py stage` once. It starts both private listeners and verifies readiness and signed-out route ownership. The staged files preserve before and after edge images. Review their diff and verify that the HTTP and foreground method boundaries are correct. Confirm configuration and resource isolation on the actual host.
4. Run `python3 -B transition.py deploy` once. Verify the public response, new listener and workers, unchanged PostgreSQL revision, unrelated services, and the original Nginx master. Confirm that traffic moved and all original Nginx accepting listener descriptors closed. Keep original accepted work on its original processes while it drains.
5. Run `python3 -B transition.py retire` after the previous listener, direct callers, original accepting descriptors, and per-worker work counts are reconciled. Retirement disables the boot link and stops the old unit. Keep the original unit and release image as recovery evidence.

The two HTTP workers and four foreground workers together can add at most twenty regular PostgreSQL connections under the installed pool settings, including foreground LISTEN sessions. The production unit budgets are lower than the separate benchmark fixture. Published benchmark results do not establish a production maximum.

After a failed or interrupted command, inspect the original receipts, process state, route bytes, and Nginx worker generation. A lost reply can follow a successful operation. To route back after a completed switch, first ensure the original generation can read all currently admitted formats, then restore the exact reviewed before-image and validate it before a graceful reload. A database restore or schema downgrade is unnecessary for this transition.
