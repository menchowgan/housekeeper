use std::{
    fs,
    path::PathBuf,
    sync::atomic::{AtomicBool, Ordering},
    time::Duration,
};
use tauri::{
    menu::{Menu, MenuItem, PredefinedMenuItem},
    tray::TrayIconBuilder,
    webview::NewWindowResponse,
    AppHandle, Manager, Url, WebviewUrl, WebviewWindow, WebviewWindowBuilder,
};
use tauri_plugin_autostart::ManagerExt;
use tauri_plugin_global_shortcut::{GlobalShortcutExt, ShortcutState};

struct ShortcutActive(AtomicBool);

fn config(app: &AppHandle) -> Result<PathBuf, String> {
    app.path()
        .app_config_dir()
        .map(|dir| dir.join("server.txt"))
        .map_err(|_| "找不到配置目录".into())
}

fn server(input: &str) -> Result<Url, String> {
    let url = Url::parse(input.trim()).map_err(|_| "请输入完整地址，包含 http:// 或 https://")?;
    if !url.username().is_empty()
        || url.password().is_some()
        || url.path() != "/"
        || url.query().is_some()
        || url.fragment().is_some()
        || url.host_str().is_none()
    {
        return Err("请只填写网站根地址，不含账号、路径或参数".into());
    }
    let host = url.host_str().unwrap();
    let local = matches!(host, "localhost" | "[::1]")
        || host.ends_with(".local")
        || host
            .parse::<std::net::Ipv4Addr>()
            .is_ok_and(|ip| ip.is_private() || ip.is_loopback());
    if url.scheme() != "https" && !(url.scheme() == "http" && local) {
        return Err("非本机或局域网地址必须使用 HTTPS".into());
    }
    Ok(url)
}

fn show(w: &WebviewWindow) {
    let _ = w.unminimize();
    let _ = w.show();
    let _ = w.set_focus();
}
fn workspace(app: &AppHandle) -> Option<WebviewWindow> {
    app.get_webview_window("home")
        .or_else(|| app.get_webview_window("alternate"))
}
fn restore(app: &AppHandle) {
    if let Some(w) = workspace(app).or_else(|| app.get_webview_window("setup")) {
        show(&w);
    }
}

#[tauri::command]
fn preferences(app: AppHandle) -> Result<(String, bool, bool), String> {
    let saved = fs::read_to_string(config(&app)?).unwrap_or_default();
    Ok((
        saved,
        app.autolaunch().is_enabled().unwrap_or(false),
        app.state::<ShortcutActive>().0.load(Ordering::Relaxed),
    ))
}

#[tauri::command]
fn startup(app: AppHandle, enabled: bool) -> Result<(), String> {
    let manager = app.autolaunch();
    if enabled {
        manager.enable()
    } else {
        manager.disable()
    }
    .map_err(|_| "登录启动设置失败，请检查系统设置中的登录项".into())
}

#[tauri::command]
async fn connect(window: WebviewWindow, address: String) -> Result<(), String> {
    let url = server(&address)?;
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(7))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|_| "无法初始化连接")?;
    let check = client
        .get(url.join("api/auth/me").unwrap())
        .send()
        .await
        .map_err(|_| "连接失败，请检查服务器地址、网络或 HTTPS 证书")?;
    if check.status() != 401 {
        return Err("未找到 Housekeeper 登录接口，请填写网页端根地址".into());
    }
    let page = client
        .get(url.clone())
        .send()
        .await
        .map_err(|_| "无法读取网页")?;
    if !page.status().is_success() || !page.text().await.unwrap_or_default().contains("id=\"app\"")
    {
        return Err("未找到 Housekeeper 页面，请确认填写的是网页端口".into());
    }
    let app = window.app_handle();
    let file = config(app)?;
    fs::create_dir_all(file.parent().unwrap()).map_err(|_| "无法创建设置目录")?;
    let old = workspace(app);
    if let Some(w) = &old {
        if w.url().is_ok_and(|u| u.origin() == url.origin()) {
            w.reload().map_err(|_| "刷新失败")?;
            show(w);
            let _ = window.hide();
            return Ok(());
        }
    }
    let label = if old.as_ref().is_some_and(|w| w.label() == "home") {
        "alternate"
    } else {
        "home"
    };
    let origin = url.origin();
    let w = WebviewWindowBuilder::new(app, label, WebviewUrl::External(url.clone()))
        .title("Housekeeper")
        .inner_size(1250., 820.)
        .min_inner_size(760., 540.)
        .center()
        .visible(false)
        .on_navigation(move |next| next.origin() == origin)
        .on_new_window(|_, _| NewWindowResponse::Deny)
        .build()
        .map_err(|_| "无法创建主窗口")?;
    if fs::write(file, url.as_str()).is_err() {
        let _ = w.destroy();
        return Err("无法保存服务器地址".into());
    }
    if let Some(previous) = old {
        let _ = previous.destroy();
    }
    show(&w);
    let _ = window.hide();
    Ok(())
}

fn main() {
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _, _| restore(app)))
        .plugin(tauri_plugin_autostart::Builder::new().build())
        .plugin(tauri_plugin_global_shortcut::Builder::new().build())
        .manage(ShortcutActive(AtomicBool::new(false)))
        .invoke_handler(tauri::generate_handler![preferences, startup, connect])
        .setup(|app| {
            let shortcut = app
                .global_shortcut()
                .on_shortcut("Control+Alt+H", |app, _, event| {
                    if event.state == ShortcutState::Pressed {
                        restore(app)
                    }
                })
                .is_ok();
            app.state::<ShortcutActive>()
                .0
                .store(shortcut, Ordering::Relaxed);
            let item = |id, name| MenuItem::with_id(app, id, name, true, None::<&str>);
            let open = item(
                "open",
                if shortcut {
                    "打开 Housekeeper    ⌃⌥H"
                } else {
                    "打开 Housekeeper"
                },
            )?;
            let settings = item("settings", "连接设置…")?;
            let refresh = item("refresh", "重新载入")?;
            let quit = item("exit", "退出 Housekeeper")?;
            let line = PredefinedMenuItem::separator(app)?;
            let menu = Menu::with_items(app, &[&open, &refresh, &settings, &line, &quit])?;
            TrayIconBuilder::new()
                .icon(tauri::include_image!("icons/32x32.png"))
                .tooltip("Housekeeper")
                .menu(&menu)
                .on_menu_event(|app, event| match event.id.as_ref() {
                    "exit" => app.exit(0),
                    "open" => restore(app),
                    "settings" => {
                        if let Some(w) = app.get_webview_window("setup") {
                            show(&w)
                        }
                    }
                    "refresh" => {
                        if let Some(w) = workspace(app) {
                            let _ = w.reload();
                            show(&w)
                        }
                    }
                    _ => {}
                })
                .build(app)?;
            Ok(())
        })
        .on_window_event(|w, event| {
            if let tauri::WindowEvent::CloseRequested { api, .. } = event {
                api.prevent_close();
                let _ = w.hide();
            }
        })
        .build(tauri::generate_context!())
        .expect("Housekeeper startup")
        .run(|app, event| {
            if let tauri::RunEvent::Reopen { .. } = event {
                restore(app)
            }
        });
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn server_addresses() {
        for valid in [
            "https://home.example.org",
            "http://192.168.1.8:15173",
            "http://127.0.0.1:15173",
            "http://[::1]:5173",
            "http://nas.local",
        ] {
            assert!(server(valid).is_ok(), "{valid}");
        }
        for invalid in [
            "file:///",
            "tauri://localhost",
            "https://name:password@home.local",
            "http://example.org",
            "https://example.org/?token=x",
            "https://example.org/api",
            "http://192.168.1.2.example.org",
        ] {
            assert!(server(invalid).is_err(), "{invalid}");
        }
    }
}
