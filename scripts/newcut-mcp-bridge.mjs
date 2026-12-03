#!/usr/bin/env node
/**
 * Zero-dependency MCP stdio <-> HTTP bridge for Newcut Android App.
 *
 * Usage:
 *   NEWCUT_URL=http://127.0.0.1:8765/mcp NEWCUT_TOKEN=nc_xxx node scripts/newcut-mcp-bridge.mjs
 */

import readline from "node:readline";

const endpoint = process.env.NEWCUT_URL || "http://127.0.0.1:8765/mcp";
const token = process.env.NEWCUT_TOKEN || "";

const rl = readline.createInterface({
  input: process.stdin,
  crlfDelay: Infinity,
});

rl.on("line", async (line) => {
  const trimmed = line.trim();
  if (!trimmed) return;

  let parsed;
  try {
    parsed = JSON.parse(trimmed);
  } catch (err) {
    process.stdout.write(
      JSON.stringify({
        jsonrpc: "2.0",
        id: null,
        error: { code: -32700, message: `Invalid JSON: ${err.message}` },
      }) + "\n"
    );
    return;
  }

  try {
    const res = await fetch(endpoint, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify(parsed),
    });

    const text = await res.text();
    if (parsed.id !== undefined && parsed.id !== null) {
      process.stdout.write(text.trim() + "\n");
    }
  } catch (err) {
    if (parsed.id !== undefined && parsed.id !== null) {
      process.stdout.write(
        JSON.stringify({
          jsonrpc: "2.0",
          id: parsed.id,
          error: {
            code: -32000,
            message: `Failed to reach Newcut MCP server at ${endpoint}: ${err.message}`,
          },
        }) + "\n"
      );
    }
  }
});
