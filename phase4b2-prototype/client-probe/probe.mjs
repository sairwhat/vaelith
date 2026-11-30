import minecraft from "minecraft-protocol";

const [portArgument, mode] = process.argv.slice(2);
const port = Number(portArgument);
if (!Number.isInteger(port) || port < 1 || port > 65_535 || !["gate", "channel"].includes(mode)) {
  throw new Error("Usage: pnpm probe -- <loopback-port> gate|channel");
}

let loggedIn = false;
let finished = false;
let configurationReached = false;
let configurationTimer;
const client = minecraft.createClient({
  host: "127.0.0.1",
  port,
  username: "VaelithP4B2Probe",
  auth: "offline",
  version: "1.21.11",
  hideErrors: true
});

client.on("state", (state) => {
  console.log(`CLIENT_STATE_${String(state).toUpperCase()}`);
  if (state !== "configuration" || configurationReached) return;
  configurationReached = true;
  console.log("SIMULATED_OFFLINE_CLIENT_REACHED_CONFIGURATION");
  if (mode === "channel") {
    client.write("custom_payload", {
      channel: "vaelith:p4b2",
      data: Buffer.from([0x56, 0x41, 0x50, 0x32, 0x01, 0x02, 0x00])
    });
    console.log("SIMULATED_CLIENT_SENT_UNTRUSTED_CONTROL_PAYLOAD_DURING_CONFIGURATION");
  }
  configurationTimer = setTimeout(() => {
    finish("SIMULATED_CONFIGURATION_PROBE_COMPLETED", 0);
  }, 8_000);
});
client.on("packet", (_packet, metadata) => {
  if (["success", "custom_payload", "select_known_packs", "tags", "finish_configuration", "login"].includes(metadata?.name)) {
    console.log(`CLIENTBOUND_${metadata.name}`);
  }
  if (metadata?.name === "custom_payload") {
    console.log(`CLIENTBOUND_PLUGIN_CHANNEL=${_packet.channel}`);
  }
});

const timeout = setTimeout(() => {
  finish("PROBE_TIMEOUT", 1);
}, 15_000);

client.on("login", () => {
  loggedIn = true;
  console.log("SIMULATED_OFFLINE_CLIENT_REACHED_PLAY");
  clearTimeout(configurationTimer);
  if (mode === "channel") {
    client.write("custom_payload", {
      channel: "vaelith:p4b2",
      data: Buffer.from([0x56, 0x41, 0x50, 0x32, 0x01, 0x02, 0x00])
    });
    console.log("SIMULATED_CLIENT_SENT_UNTRUSTED_CONTROL_PAYLOAD_DURING_PLAY");
  }
  setTimeout(() => finish("SIMULATED_PLAY_PROBE_COMPLETED", 0), 1_000);
});

client.on("end", () => {
  finish(loggedIn ? "CLIENT_DISCONNECTED_AFTER_PLAY" : "DISCONNECTED_BEFORE_CONFIGURATION", 1, false);
});

client.on("error", (failure) => {
  finish(`CLIENT_ERROR_${failure?.name ?? "UNKNOWN"}`, 1);
});

function finish(message, exitCode, closeSocket = true) {
  if (finished) return;
  finished = true;
  clearTimeout(timeout);
  console.log(message);
  process.exitCode = exitCode;
  if (closeSocket) client.socket?.destroy();
}
