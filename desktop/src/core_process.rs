use std::path::PathBuf;
use std::process::{Child, Command, Stdio};

#[derive(Clone, Debug)]
pub struct Paths {
    pub data_dir: PathBuf,
    pub state_dir: PathBuf,
    pub runtime_dir: PathBuf,
    pub db: PathBuf,
    pub socket: PathBuf,
    pub status: PathBuf,
}

fn home() -> PathBuf {
    std::env::var_os("HOME")
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from("."))
}

fn xdg_root(value: Option<std::ffi::OsString>, fallback: PathBuf) -> PathBuf {
    match value {
        Some(value) if !value.is_empty() => PathBuf::from(value),
        _ => fallback,
    }
}

pub fn paths() -> Paths {
    let data_dir = xdg_root(
        std::env::var_os("XDG_DATA_HOME"),
        home().join(".local").join("share"),
    )
    .join("tipot");
    let state_dir = xdg_root(
        std::env::var_os("XDG_STATE_HOME"),
        home().join(".local").join("state"),
    )
    .join("tipot");
    let runtime_dir = match std::env::var_os("XDG_RUNTIME_DIR") {
        Some(value) if !value.is_empty() => PathBuf::from(value).join("tipot"),
        _ => state_dir.clone(),
    };
    Paths {
        db: data_dir.join("tipot.db"),
        socket: runtime_dir.join("tipot.sock"),
        status: state_dir.join("sync-status.json"),
        data_dir,
        state_dir,
        runtime_dir,
    }
}

pub fn core_binary() -> String {
    match std::env::var("TIPOT_CORE_BIN") {
        Ok(value) if !value.trim().is_empty() => value.trim().to_string(),
        _ => "tipot-core".to_string(),
    }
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
        let child = Command::new(&binary)
            .arg("socket")
            .arg("-addr")
            .arg(addr)
            .arg("-db")
            .arg(&paths.db)
            .arg("-socket")
            .arg(&paths.socket)
            .arg("-status")
            .arg(&paths.status)
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::inherit())
            .spawn()
            .map_err(|error| format!("Could not start {binary}: {error}"))?;
        self.child = Some(child);
        Ok(())
    }

    pub fn stop(&mut self) {
        if let Some(mut child) = self.child.take() {
            let _ = child.kill();
            let _ = child.wait();
        }
    }

    pub fn running(&self) -> bool {
        self.child.is_some()
    }
}

impl Drop for CoreProcess {
    fn drop(&mut self) {
        self.stop();
    }
}
