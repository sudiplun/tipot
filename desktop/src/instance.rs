#[cfg(unix)]
mod system {
    use std::os::unix::fs::PermissionsExt;
    use std::os::unix::net::{UnixListener, UnixStream};
    use std::path::Path;

    pub fn acquire(dir: &Path, on_focus: impl Fn() + Send + 'static) -> bool {
        let path = dir.join("desktop.lock");
        let listener = match UnixListener::bind(&path) {
            Ok(listener) => {
                let _ = std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o600));
                listener
            }
            Err(_) => {
                if UnixStream::connect(&path).is_ok() {
                    return false;
                }
                let _ = std::fs::remove_file(&path);
                match UnixListener::bind(&path) {
                    Ok(listener) => listener,
                    Err(_) => return false,
                }
            }
        };
        std::thread::spawn(move || {
            for stream in listener.incoming() {
                if stream.is_ok() {
                    on_focus();
                }
            }
        });
        true
    }
}

#[cfg(any(windows, test))]
mod loopback {
    use std::io::{Read, Write};
    use std::net::{Ipv4Addr, SocketAddr, TcpListener, TcpStream};
    use std::path::Path;
    use std::time::Duration;

    const GREETING: &[u8; 13] = b"tipot-desktop";
    const TIMEOUT: Duration = Duration::from_millis(500);

    fn greeted(stream: &mut TcpStream) -> bool {
        let mut greeting = [0; GREETING.len()];
        stream.set_read_timeout(Some(TIMEOUT)).is_ok()
            && stream.read_exact(&mut greeting).is_ok()
            && &greeting == GREETING
    }

    fn running(port: u16) -> bool {
        let address = SocketAddr::from((Ipv4Addr::LOCALHOST, port));
        TcpStream::connect_timeout(&address, TIMEOUT)
            .is_ok_and(|mut stream| stream.write_all(GREETING).is_ok() && greeted(&mut stream))
    }

    pub fn acquire(dir: &Path, on_focus: impl Fn() + Send + 'static) -> bool {
        let path = dir.join("desktop.port");
        let port = std::fs::read_to_string(&path)
            .ok()
            .and_then(|text| text.trim().parse().ok());
        if port.is_some_and(running) {
            return false;
        }
        let Ok(listener) = TcpListener::bind((Ipv4Addr::LOCALHOST, 0)) else {
            return true;
        };
        if let Ok(address) = listener.local_addr() {
            let _ = std::fs::write(&path, address.port().to_string());
        }
        std::thread::spawn(move || {
            for mut stream in listener.incoming().flatten() {
                if greeted(&mut stream) {
                    let _ = stream.write_all(GREETING);
                    on_focus();
                }
            }
        });
        true
    }
}

#[cfg(windows)]
use loopback as system;

pub use system::acquire;

#[cfg(test)]
mod tests {
    use std::sync::mpsc;
    use std::time::Duration;

    use super::loopback;

    #[test]
    fn second_start_focuses_the_first() {
        let dir = std::env::temp_dir().join(format!("tipot-instance-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join("desktop.port"), "1").unwrap();
        let (sender, receiver) = mpsc::channel();
        assert!(loopback::acquire(&dir, move || {
            let _ = sender.send(());
        }));
        assert!(!loopback::acquire(&dir, || {}));
        assert!(receiver.recv_timeout(Duration::from_secs(2)).is_ok());
        std::fs::remove_dir_all(&dir).unwrap();
    }
}
