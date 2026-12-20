"use strict";
// Saves the type and stack frames of an uncaught Matter server error for Casa Server, which decides
// whether to send it to Sentry (only with the user's permission). The message is never saved: it can
// hold node IDs, addresses or names. Uses uncaughtExceptionMonitor, so Node's own behaviour is unchanged.
const fs = require("fs");

const TARGET = "/data/.casa-crash.json";
const MAX_FRAMES = 60;
const MAX_CHAIN = 5;
const SAFE = /^[A-Za-z0-9_.$<>@/:+ -]{1,160}$/;

function filename(raw) {
  let file = raw.replace(/^file:\/\//, "");
  const modules = file.lastIndexOf("/node_modules/");
  if (modules >= 0) return file.slice(modules + "/node_modules/".length);
  if (file.startsWith("node:")) return file;
  return file.split("/").pop();
}

function frames(error) {
  const lines = String(error && error.stack || "").split("\n").slice(1);
  const out = [];
  for (const line of lines) {
    const match = /^\s*at (?:(.*?) \()?(.*?):(\d+):(\d+)\)?$/.exec(line);
    if (!match) continue;
    const frame = { filename: filename(match[2]), lineno: Number(match[3]), colno: Number(match[4]) };
    if (match[1] && SAFE.test(match[1])) frame.function = match[1];
    if (!SAFE.test(frame.filename)) delete frame.filename;
    frame.in_app = /^(matter-server|@matter|@project-chip)\//.test(frame.filename || "");
    out.push(frame);
  }
  return out.slice(0, MAX_FRAMES).reverse(); // Sentry lists the caller first.
}

function type(error) {
  const name = error && (error.constructor && error.constructor.name || error.name);
  return typeof name === "string" && /^[A-Za-z0-9_.$]{1,60}$/.test(name) ? name : "Error";
}

process.on("uncaughtExceptionMonitor", (error, origin) => {
  try {
    const chain = [];
    for (let e = error; e && chain.length < MAX_CHAIN && !chain.includes(e); e = e.cause) chain.push(e);
    const values = chain.reverse().map((e) => ({ type: type(e), stacktrace: { frames: frames(e) } }));
    const report = { origin: origin === "unhandledRejection" ? "unhandledRejection" : "uncaughtException", values };
    fs.writeFileSync(TARGET + ".tmp", JSON.stringify(report));
    fs.renameSync(TARGET + ".tmp", TARGET);
  } catch (ignored) {
    // Reporting must never change how the server fails.
  }
});
