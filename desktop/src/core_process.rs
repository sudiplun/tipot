use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};

#[derive(Clone, Debug)]
pub struct Paths {
    pub data_dir: PathBuf,
    pub state_dir: PathBuf,
    pub runtime_dir: PathBuf,
    pub db: PathBuf,
    #[cfg(not(any(target_os = "macos", windows)))]
    pub socket: PathBuf,
    #[cfg(not(any(target_os = "macos", windows)))]
    pub status: PathBuf,
}

#[cfg(target_os = "macos")]
pub const DEVICE_NAME: &str = "Mac";
#[cfg(windows)]
pub const DEVICE_NAME: &str = "Windows desktop";
#[cfg(not(any(target_os = "macos", windows)))]
pub const DEVICE_NAME: &str = "Linux desktop";

fn home() -> PathBuf {
    std::env::home_dir().unwrap_or_else(|| PathBuf::from("."))
}

#[cfg(target_os = "macos")]
fn default_roots() -> (PathBuf, PathBuf) {
    let root = home().join("Library").join("Application Support");
    (root.clone(), root)
}

#[cfg(windows)]
fn default_roots() -> (PathBuf, PathBuf) {
    let root = xdg_root(
        std::env::var_os("LOCALAPPDATA"),
        home().join("AppData").join("Local"),
    );
    (root.clone(), root)
}

#[cfg(not(any(target_os = "macos", windows)))]
fn default_roots() -> (PathBuf, PathBuf) {
    let local = home().join(".local");
    (local.join("share"), local.join("state"))
}

fn xdg_root(value: Option<std::ffi::OsString>, fallback: PathBuf) -> PathBuf {
    match value {
        Some(value) if !value.is_empty() => PathBuf::from(value),
        _ => fallback,
    }
}

pub fn paths() -> Paths {
    let (data_root, state_root) = default_roots();
    let data_dir = xdg_root(std::env::var_os("XDG_DATA_HOME"), data_root).join("tipot");
    let state_dir = xdg_root(std::env::var_os("XDG_STATE_HOME"), state_root).join("tipot");
    let runtime_dir = match std::env::var_os("XDG_RUNTIME_DIR") {
        Some(value) if !value.is_empty() => PathBuf::from(value).join("tipot"),
        _ => state_dir.clone(),
    };
    Paths {
        db: data_dir.join("tipot.db"),
        #[cfg(not(any(target_os = "macos", windows)))]
        socket: runtime_dir.join("tipot.sock"),
        #[cfg(not(any(target_os = "macos", windows)))]
        status: state_dir.join("sync-status.json"),
        data_dir,
        state_dir,
        runtime_dir,
    }
}

pub fn core_binary() -> PathBuf {
    if let Ok(value) = std::env::var("TIPOT_CORE_BIN")
        && !value.trim().is_empty()
    {
        return PathBuf::from(value.trim());
    }
    let name = format!("tipot-core{}", std::env::consts::EXE_SUFFIX);
    std::env::current_exe()
        .ok()
        .map(|app| app.with_file_name(&name))
        .filter(|core| core.is_file())
        .unwrap_or_else(|| PathBuf::from(name))
}

#[cfg(not(any(target_os = "macos", windows)))]
fn core_command(binary: &Path, paths: &Paths, addr: &str) -> Command {
    let mut command = Command::new(binary);
    command
        .args(["socket", "-addr", addr, "-db"])
        .arg(&paths.db)
        .arg("-socket")
        .arg(&paths.socket)
        .arg("-status")
        .arg(&paths.status);
    command
}

#[cfg(any(target_os = "macos", windows))]
fn core_command(binary: &Path, paths: &Paths, addr: &str) -> Command {
    let mut command = Command::new(binary);
    command.args(["serve", "-addr", addr, "-db"]).arg(&paths.db);
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        command.creation_flags(CREATE_NO_WINDOW);
    }
    command
}

pub struct CoreProcess {
    child: Option<Child>,
}

impl CoreProcess {
    pub fn new() -> Self {
        Self { child: None }
    }

    pub fn start(&mut self, paths: &Paths, addr: &str) -> Result<(), String> {
        if self.child.is_some() {
            return Ok(());
        }
        for dir in [&paths.data_dir, &paths.state_dir, &paths.runtime_dir] {
            std::fs::create_dir_all(dir)
                .map_err(|error| format!("Could not create {}: {error}", dir.display()))?;
        }
        let binary = core_binary();
        let child = core_command(&binary, paths, addr)
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::inherit())
            .spawn()
            .map_err(|error| format!("Could not start {}: {error}", binary.display()))?;
        self.child = Some(child);
        Ok(())
    }

    pub fn stop(&mut self) {
        if let Some(mut child) = self.child.take() {
            let _ = child.kill();
            let _ = child.wait();
        }
    }
}

impl Drop for CoreProcess {
    fn drop(&mut self) {
        self.stop();
    }
}
