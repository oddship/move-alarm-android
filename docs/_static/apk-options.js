(async () => {
  const arm64 = document.querySelector("[data-apk-arm64]");
  const primary = document.querySelector("[data-apk-primary]");
  const options = document.querySelector("[data-apk-options]");
  const recommendation = document.querySelector("[data-apk-recommendation]");
  if (!arm64 || !primary || !options || options.hidden || !recommendation) return;

  const hints = navigator.userAgentData;
  const ua = navigator.userAgent;
  const android = hints?.platform ? hints.platform.toLowerCase() === "android" : /\bAndroid\b/i.test(ua);
  if (!android) return;

  let supportsArm64 = /\b(?:aarch64|arm64)\b/i.test(ua);
  try {
    const values = await hints?.getHighEntropyValues(["architecture", "bitness"]);
    if (values?.architecture && values.bitness) {
      supportsArm64 = values.architecture === "arm" && values.bitness === "64";
    }
  } catch {
    // The browser may withhold these hints. Both downloads remain available.
  }
  if (!supportsArm64) return;

  primary.href = arm64.href;
  recommendation.hidden = false;
})();
