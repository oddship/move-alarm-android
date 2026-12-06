(async () => {
  const arm64 = document.querySelector("[data-apk-arm64]");
  const universal = document.querySelector("[data-apk-universal]");
  const recommendation = document.querySelector("[data-apk-recommendation]");
  if (!arm64 || arm64.hidden || !universal || !recommendation) return;

  universal.textContent = "Universal APK";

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

  arm64.classList.remove("outline");
  arm64.classList.add("move-download");
  universal.classList.remove("move-download");
  universal.classList.add("outline");
  if (!arm64.parentElement.contains(document.activeElement)) arm64.parentElement.prepend(arm64);
  recommendation.hidden = false;
})();
