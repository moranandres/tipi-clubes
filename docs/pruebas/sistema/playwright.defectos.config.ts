import { defineConfig } from "@playwright/test";
import { prepararVariables } from "./apoyo/corrida.ts";

prepararVariables("defectos");

export default defineConfig({
  testDir: "./defectos",
  outputDir: "./test-results/defectos",
  globalSetup: "./apoyo/preparacion.ts",
  fullyParallel: false,
  workers: 1,
  retries: 0,
  forbidOnly: true,
  timeout: 120_000,
  reporter: [["list"]],
  use: { trace: "off", video: "off", screenshot: "off" },
});
