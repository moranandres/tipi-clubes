import { defineConfig } from "@playwright/test";
import { prepararVariables } from "./apoyo/corrida.ts";

prepararVariables();

export default defineConfig({
  testDir: "./casos",
  outputDir: "./test-results",
  globalSetup: "./apoyo/preparacion.ts",
  fullyParallel: false,
  workers: 1,
  retries: 0,
  forbidOnly: true,
  timeout: 120_000,
  reporter: [["./apoyo/informe.ts"]],
  use: { trace: "off", video: "off", screenshot: "off" },
});
