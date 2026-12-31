const { invoke } = window.__TAURI__.core;
const address = document.querySelector("#address");
const statusLine = document.querySelector("#status");
const startup = document.querySelector("#startup");
const button = document.querySelector("#connect");
function message(text, error = false) {
  statusLine.textContent = String(text);
  statusLine.classList.toggle("error", error);
}
document.querySelector("#local").onclick = () => {
  address.value = "http://127.0.0.1:15173";
  address.focus();
};
startup.onchange = async () => {
  startup.disabled = true;
  try {
    await invoke("startup", { enabled: startup.checked });
    message(startup.checked ? "已开启登录启动" : "已关闭登录启动");
  } catch (e) {
    startup.checked = !startup.checked;
    message(e, true);
  } finally {
    startup.disabled = false;
  }
};
async function connect() {
  if (button.disabled) return;
  button.disabled =
    address.disabled =
    document.querySelector("#local").disabled =
      true;
  message("正在检查服务…");
  try {
    await invoke("connect", { address: address.value });
    message("已连接。重新连接会刷新页面，请先保存修改。");
  } catch (e) {
    message(e, true);
  } finally {
    button.disabled =
      address.disabled =
      document.querySelector("#local").disabled =
        false;
  }
}
document.querySelector("form").onsubmit = (e) => {
  e.preventDefault();
  connect();
};
invoke("preferences")
  .then(([saved, enabled, active]) => {
    address.value = saved;
    startup.checked = enabled;
    document.querySelector("#hotkey").textContent = active
      ? "唤起窗口  ⌃ ⌥ H"
      : "快捷键不可用";
    button.disabled = startup.disabled = false;
    if (saved) connect();
    else address.focus();
  })
  .catch((e) => message(e, true));
