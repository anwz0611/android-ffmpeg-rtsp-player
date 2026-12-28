const one = (selector) => document.querySelector(selector);
const all = (selector) => Array.from(document.querySelectorAll(selector));
const en = document.documentElement.lang === "en";
const t = (zh, english) => (en ? english : zh);
const assets = new URL("./assets/", document.currentScript.src);
function selectButton(attr, value) {
  all("[" + attr + "]").forEach((btn) =>
    btn.setAttribute("aria-pressed", String(btn.getAttribute(attr) === value)),
  );
}

const form = one("#settings");
const code = one("#code");
const urls = {
  RTSP: "rtsp://camera.example/live",
  RTMP: "rtmp://camera.example/live/stream",
  SRT: "srt://camera.example:9000?mode=caller&latency=120000",
  HLS: "https://camera.example/live/index.m3u8",
  "HTTPS MP4": "https://camera.example/video.mp4",
};
const dependencies = `dependencies {
    implementation(files("libs/ffmpegrtsp-lib.aar"))
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-common:2.8.7")
}`;
const manifest = `<!-- ${t("在 <manifest> 下添加网络权限", "Add network access under <manifest>")} -->
<uses-permission android:name="android.permission.INTERNET" />

<!-- ${t("在已有的 <application> 内注册 Activity", "Register inside the existing <application>")} -->
<activity android:name=".PlayerActivity" android:exported="false" />`;
let language = "kt",
  file = "activity";
function activity({ protocol, transport, decoder, audio }, language) {
  const java = language === "java";
  const end = java ? ";" : "";
  const prefix = java ? "new " : "";
  const imports = [
    "android.os.Bundle",
    "android.view.SurfaceView",
    "androidx.appcompat.app.AppCompatActivity",
  ];
  const api = ["StreamPlayer"];
  const options = [];
  if (decoder === "software") {
    api.push("VideoOptions");
    options.push(".video(VideoOptions.software(StreamConfig.SoftwareRenderMode.OPENGL))");
  }
  if (audio) {
    api.push("AudioOptions");
    options.push(".audio(AudioOptions.enabled())");
  }
  if (protocol === "RTSP" && transport === "UDP") {
    api.push("NetworkOptions");
    options.push(
      ".network(NetworkOptions.builder()\n                .rtspTransport(StreamConfig.TransportProtocol.UDP)\n                .build())",
    );
  }
  const body = [(java ? "String" : "val") + ' url = "' + urls[protocol] + '"' + end];
  if (options.length) {
    api.push("StreamConfig");
    body.push(
      `${java ? "StreamConfig" : "val"} config = ${prefix}StreamConfig.Builder(url)`,
      ...options.map((s) => "    " + s),
      "    .build()" + end,
      "StreamPlayer.playWithConfig(this, video, config)" + end,
    );
  } else body.push("StreamPlayer.play(this, video, url)" + end);
  imports.push(...api.sort().map((name) => "com.jxj.ffmpegrtsp.lib.api." + name));
  const header = imports.map((name) => "import " + name + end).join("\n");
  const open = java
    ? `public class PlayerActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        SurfaceView video = new SurfaceView(this);
        setContentView(video);`
    : `class PlayerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = SurfaceView(this)
        setContentView(video)`;
  return `${header}

${open}
        ${body.join("\n        ")}
    }
}`;
}
// Only the preset names are shared. Stream addresses always remain placeholders.
const params = new URLSearchParams(location.search);
for (const select of form.querySelectorAll("select")) {
  const preset = params.get(select.name);
  if ([...select.options].some((option) => option.value === preset)) select.value = preset;
}
form.elements.audio.checked = params.get("audio") === "on";
if (params.get("language") === "java") language = "java";
const share = one("#share");
const shareLabel = share.textContent;
let shareTimer;
function presetUrl(base) {
  const url = new URL(base, location.href);
  const settings = new FormData(form);
  if (settings.get("protocol") !== "RTSP") settings.delete("transport");
  settings.set("language", language);
  url.search = new URLSearchParams(settings).toString();
  url.hash = "start";
  return url.href;
}
share.onclick = async () => {
  clearTimeout(shareTimer);
  const url = presetUrl(location.pathname);
  try {
    await navigator.clipboard.writeText(url);
    share.textContent = t("配置链接已复制", "Link copied");
  } catch {
    window.prompt(t("复制此配置链接", "Copy this settings link"), url);
  }
  shareTimer = setTimeout(() => (share.textContent = shareLabel), 2000);
};
const languageLink = one("#language");
const languageBase = languageLink.href;
languageLink.addEventListener("click", () => {
  const target = new URL(languageBase);
  if (location.hash === "#start" || form.matches(":focus-within") || params.has("protocol"))
    languageLink.href = presetUrl(languageBase);
  else {
    target.hash = location.hash;
    languageLink.href = target.href;
  }
});
const copyLabel = one("#copy span");
const initialLabel = copyLabel.textContent;
let timer;
function refresh() {
  share.textContent = shareLabel;
  const settings = Object.fromEntries(new FormData(form));
  one("#transport").hidden = settings.protocol !== "RTSP";
  const files = {
    gradle: ["app/build.gradle.kts", dependencies],
    xml: ["AndroidManifest.xml", manifest],
    activity: ["PlayerActivity." + language, activity(settings, language)],
  };
  selectButton("data-file", file);
  selectButton("data-language", language);
  one("#file").textContent = files[file][0];
  code.textContent = files[file][1];
  copyLabel.textContent = initialLabel;
}
form.onchange = () => {
  file = "activity";
  refresh();
};
all("[data-language]").forEach(
  (btn) =>
    (btn.onclick = () => {
      language = btn.dataset.language;
      file = "activity";
      refresh();
    }),
);
all("[data-file]").forEach(
  (btn) =>
    (btn.onclick = () => {
      file = btn.dataset.file;
      refresh();
    }),
);
refresh();
one("#copy").onclick = async () => {
  clearTimeout(timer);
  try {
    await navigator.clipboard.writeText(code.textContent);
    copyLabel.textContent = t("已复制", "Copied");
  } catch {
    const selection = window.getSelection();
    selection.selectAllChildren(code);
    copyLabel.textContent = t("已选中，请手动复制", "Selected, copy manually");
  }
  timer = setTimeout(() => (copyLabel.textContent = initialLabel), 2200);
};

const film = one("#film");
const toggle = one("#toggle");
const progress = one(".progress div");
function controls() {
  toggle.setAttribute("aria-label", film.paused ? t("播放", "Play") : t("暂停", "Pause"));
  toggle
    .querySelector("path")
    .setAttribute("d", film.paused ? "M3 2v12l11-6z" : "M3 2h4v12H3zM10 2h4v12h-4z");
}
function play() {
  film.play().catch(controls);
}
film.onplay = film.onpause = controls;
film.ontimeupdate = () => {
  progress.style.width = ((100 * film.currentTime) / film.duration || 0) + "%";
};
toggle.onclick = () => (film.paused ? play() : film.pause());
all("[data-film]").forEach(
  (button) =>
    (button.onclick = () => {
      const key = button.dataset.film;
      selectButton("data-film", key);
      one("#feed").textContent = key === "preview" ? "02 / H.264 · 30 FPS" : "01 / OBJECT DETECTION";
      film.setAttribute("aria-label", button.textContent);
      film.poster = new URL(key + ".jpg", assets);
      film.src = new URL(key + videoExtension, assets);
      play();
    }),
);
const videoExtension = film.canPlayType('video/mp4; codecs="avc1.42E01E"') ? ".mp4" : ".webm";
if (videoExtension !== ".mp4") film.src = new URL("detection.webm", assets);
if (!matchMedia("(prefers-reduced-motion: reduce)").matches && !navigator.connection?.saveData) play();

const dialog = one("dialog");
all("[data-qr]").forEach(
  (button) =>
    (button.onclick = () => {
      const key = button.dataset.qr;
      one("#qr").src = new URL(key + ".png", assets);
      one("#direct").href = button.previousElementSibling.href;
      one("#qrtitle").textContent = key === "full" ? t("完整 AI Demo", "Full AI demo") : "Quickstart";
      dialog.showModal();
    }),
);
one("#close").onclick = () => dialog.close();
dialog.onclick = (e) => {
  if (e.target === dialog) dialog.close();
};
