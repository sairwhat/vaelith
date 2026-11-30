# Local Minecraft development servers

`leaf/` is the primary Vaelith development runtime. `folia/` is the parallel region-threading test runtime. `paper/` is reserved for future upstream compatibility checks. `velocity/` contains the isolated Phase 4A proxy feasibility runtime. Binaries and runtime state are intentionally not tracked.

## Provision

From the repository root, run:

```powershell
.\scripts\dev\Provision-DevServers.ps1
```

The script downloads the latest stable Leaf and Folia builds for Minecraft 1.21.11 from their official download services, verifies SHA-256 and file size, and records the results locally in each server directory. Leaf and Folia bind to `127.0.0.1` on ports 25565 and 25566 respectively. RCON is enabled on localhost-only ports 25575 and 25576 with randomly generated local-only passwords.

The provisioner creates `eula.txt` with `eula=false`. **Read and accept the Minecraft EULA yourself** by changing it to `eula=true` in each environment you choose to run. The start script refuses to launch if it is not accepted. No server is started by provisioning.

Velocity is provisioned separately:

```powershell
.\scripts\dev\Provision-Velocity.ps1
```

The pinned feasibility runtime is the official stable Velocity 4.3.1 build 45. The script checks the official Fill API support status, Java minimum, download origin, SHA-256, and file size. Velocity requires Java 25; official Velocity documentation currently lists Minecraft 1.7.2 through 26.3 as compatible, which includes the project's 1.21.11 target. The isolated config listens only on `127.0.0.1:25567`, enables modern forwarding with online-mode authentication, and targets a test backend at `127.0.0.1:25568`. A 256-bit forwarding secret is generated locally, and bStats telemetry is disabled for this isolated runtime. Provisioning does not change Leaf/Folia settings, create a Minecraft EULA file, or start either runtime. For a manual smoke, run `java -jar .\velocity-4.3.1-45.jar` from `development/velocity/` and type `end` to stop; the secret and config must remain private.

## Build, deploy, run and test

```powershell
.\scripts\dev\Build-Vaelith.ps1
.\scripts\dev\Deploy-Vaelith.ps1 -Server leaf
.\scripts\dev\Start-DevServer.ps1 -Server leaf -Xms 512m -Xmx 1G
.\scripts\dev\Test-Vaelith.ps1 -Server leaf
.\scripts\dev\Stop-DevServer.ps1 -Server leaf
```

`Start-DevServer.ps1`, `Deploy-Vaelith.ps1`, `Test-Vaelith.ps1`, and `Stop-DevServer.ps1` accept either `leaf` or `folia`. The start script defaults to `-Xms1G -Xmx2G`; override these with validated `-Xms` and `-Xmx` values from 1K through 64G, where the initial heap may not exceed the maximum. The successful PostgreSQL smoke configuration on the memory-constrained development host was `-Xms512m -Xmx1G`. The Phase 1 plugin provides core configuration, module/service lifecycle, and the `VaelithScheduler`; no domain/gameplay modules are included. `/vaelith scheduler-check` is an operator-only diagnostic for scheduler ownership and cancellation. Its `folia-supported` declaration is limited to this implementation and must be re-audited as functionality is added. `Start-DevServer.ps1` uses Java 25 or newer from `JAVA_HOME` by default. Vaelith continues to compile against Paper API 1.21.11 and emit Java 21 bytecode; there is no Leaf API dependency.

The test command waits up to 180 seconds for local RCON, executes Vaelith's version/status command, and checks the configured localhost game port. The current plugin includes the Phase 3 player-identity foundation; authentication, linking, permissions, and gameplay modules are not included. Stop sends the server's `stop` command over RCON and waits for graceful exit; it never force-kills a timed-out server.

Do not run a Minecraft server while deploying a plugin. Review local logs under each server directory when diagnosing failures. All downloaded binaries, EULA files, generated secrets, worlds, plugins, logs, and runtime files are excluded from Git.
