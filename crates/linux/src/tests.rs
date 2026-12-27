use std::fs;
use std::os::unix::fs::{symlink, PermissionsExt};
use std::os::unix::net::UnixStream;
use std::path::PathBuf;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::thread;
use std::time::{Duration, Instant};

use anyhow::Result;

use crate::client;
use crate::files::{self, Receiver};
use crate::server::{self, Sandbox};
use crate::wire::{self, Kind};

struct Folder(PathBuf);

impl Folder {
    fn new() -> Self {
        static NUMBER: AtomicUsize = AtomicUsize::new(0);

        let number = NUMBER.fetch_add(1, Ordering::Relaxed);
        let path = std::env::temp_dir().join(format!("synapse-linux-{}-{number}", std::process::id()));

        for name in ["main/work", "companion/works", "companion/caches"] {
            fs::create_dir_all(path.join(name)).unwrap();
        }

        Self(path)
    }

    fn work(&self) -> PathBuf {
        self.0.join("main/work")
    }

    fn works(&self) -> PathBuf {
        self.0.join("companion/works")
    }

    fn sandbox(&self) -> Sandbox {
        Sandbox {
            program: vec!["/usr/bin/env".into()],
            variables: vec![("PATH".into(), "/usr/bin:/bin".into()), ("HOME".into(), "/root".into())],
            works: self.works(),
            caches: self.0.join("companion/caches"),
        }
    }

    fn run(&self, line: &str, variables: &[(&str, &str)]) -> (i32, String) {
        let (near, far) = UnixStream::pair().unwrap();
        let sandbox = self.sandbox();
        let server = thread::spawn(move || server::serve(far, &sandbox));
        let variables = variables.iter().map(|(name, value)| (name.to_string(), value.to_string()));
        let start = client::start(vec!["-c".into(), line.into()], variables, "/system/bin");
        let mut out = Vec::new();
        let code = client::run(near, &start, &self.work(), &mut out).unwrap();

        server.join().unwrap().unwrap();
        assert_eq!(fs::read_dir(self.works()).unwrap().count(), 0);

        (code, String::from_utf8(out).unwrap())
    }
}

impl Drop for Folder {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

fn entry(receiver: &mut Receiver, path: &str, content: &str) -> Result<()> {
    receiver.entry(format!(r#"{{"path":{path:?},"mode":420,"content":{content}}}"#).as_bytes())
}

#[test]
fn a_command_changes_the_files_of_the_task_and_answers_its_output_and_exit_code() {
    let folder = Folder::new();
    let work = folder.work();

    fs::create_dir(work.join("src")).unwrap();
    fs::write(work.join("src/in.txt"), "a".repeat(200_000)).unwrap();
    fs::write(work.join("old.txt"), "old").unwrap();

    let line = "echo out; echo problem >&2; wc -c < src/in.txt | tr -d ' '; rm old.txt; echo > tool; chmod 755 tool; exit 7";
    let (code, text) = folder.run(line, &[]);

    assert_eq!((code, text.as_str()), (7, "out\nproblem\n200000\n"));
    assert_eq!(fs::read(work.join("src/in.txt")).unwrap().len(), 200_000);
    assert!(!work.join("old.txt").exists());
    assert_eq!(fs::metadata(work.join("tool")).unwrap().permissions().mode() & 0o777, 0o755);
}

#[test]
fn a_command_gets_the_variables_of_the_task_and_not_those_of_the_app() {
    let folder = Folder::new();
    let given = [
        ("SYNAPSE_SHARD", "2"),
        ("SYNAPSE_TOKEN", "secret"),
        ("ANDROID_DATA", "/data"),
        ("PATH", "/system/bin"),
        ("TMPDIR", "/data/user/0/app/cache"),
        ("PROOT_LOADER", "/elsewhere"),
    ];

    let line = "echo $SYNAPSE_SHARD-$SYNAPSE_TOKEN-$ANDROID_DATA-$PATH-$TMPDIR-$PROOT_LOADER-$HOME";

    assert_eq!(folder.run(line, &given).1, "2---/usr/bin:/bin---/root\n");
    assert_eq!(folder.run("echo $PATH", &[("PATH", "/usr/bin:/bin:/own")]).1, "/usr/bin:/bin:/own\n");
}

#[test]
fn the_cache_of_the_app_becomes_one_of_the_companion() {
    let folder = "/data/user/0/app/no_backup/cache/host/a.b/data";
    let given = [("SYNAPSE_CACHE", folder.to_string()), ("PIP_CACHE_DIR", format!("{folder}/pip"))];
    let start = client::start(Vec::new(), given.into_iter().map(|(name, value)| (name.to_string(), value)), "");
    let expected = [("PIP_CACHE_DIR", "/cache/pip"), ("SYNAPSE_CACHE", "/cache")];

    assert_eq!(start.cache.as_deref(), Some("data-user-0-app-no-backup-cache-host-a-b-data"));
    assert_eq!(start.variables, expected.map(|(name, value)| (name.to_string(), value.to_string())));
}

#[test]
fn a_link_to_a_file_outside_does_not_come_back() {
    let folder = Folder::new();
    let work = folder.work();
    let key = folder.0.join("main/node.key");

    fs::write(&key, "key of the node").unwrap();

    let line = format!(
        "ln -s {0} absolute; ln -s ../node.key above; mkdir d; ln -s ../../node.key d/above; ln -s d/../../node.key through; \
         echo fine > d/file; ln -s d/file inside; ln -s ../d/file d/inside",
        key.display()
    );

    assert_eq!(folder.run(&line, &[]).0, 0);

    for name in ["absolute", "above", "d/above", "through"] {
        assert!(fs::symlink_metadata(work.join(name)).is_err(), "{name}");
    }

    assert_eq!(fs::read_to_string(work.join("inside")).unwrap(), "fine\n");
    assert_eq!(fs::read_to_string(work.join("d/inside")).unwrap(), "fine\n");
}

#[test]
fn a_false_companion_writes_nothing_outside_and_no_link_that_leads_there() {
    let folder = Folder::new();
    let work = folder.work();
    let mut receiver = Receiver::new(&work);

    for path in ["../key", "/key", "d/../../key", ""] {
        assert!(entry(&mut receiver, path, r#"{"File":{"size":0}}"#).is_err(), "{path}");
    }

    for target in ["/etc/passwd", "../node.key", "a/../../node.key", "..", "."] {
        assert!(entry(&mut receiver, "link", &format!(r#"{{"Link":{{"target":{target:?}}}}}"#)).is_err(), "{target}");
    }

    symlink(&folder.0, work.join("out")).unwrap();

    assert!(entry(&mut receiver, "out/key", r#"{"File":{"size":0}}"#).is_err());
    assert!(entry(&mut receiver, "out", r#"{"File":{"size":0}}"#).is_err());
    assert!(!folder.0.join("key").exists());

    entry(&mut receiver, "small", r#"{"File":{"size":1}}"#).unwrap();

    assert!(receiver.data(b"two").is_err());
    assert!(receiver.finish().is_err());

    files::clear(&work).unwrap();

    assert!(folder.works().is_dir());
    assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
}

#[test]
fn a_hard_link_of_proot_comes_back_as_a_file() {
    let folder = Folder::new();
    let work = folder.work().canonicalize().unwrap();

    fs::write(work.join(".l2s.a0001.0002"), "same").unwrap();
    symlink(work.join(".l2s.a0001.0002"), work.join(".l2s.a0001")).unwrap();
    symlink(work.join(".l2s.a0001"), work.join("a")).unwrap();
    symlink(folder.0.join(".l2s.other"), work.join("other")).unwrap();
    fs::write(folder.0.join(".l2s.other"), "outside").unwrap();

    let mut sent = Vec::new();
    files::send(&work, &mut sent).unwrap();

    let mut frames = sent.as_slice();
    let (kind, body) = wire::read(&mut frames).unwrap().unwrap();

    assert_eq!(kind, Kind::Entry);
    assert!(String::from_utf8(body).unwrap().contains(r#""path":"a""#));
    assert_eq!(wire::read(&mut frames).unwrap().unwrap(), (Kind::Data, b"same".to_vec()));
    assert!(wire::read(&mut frames).unwrap().is_none());
}

#[test]
fn the_command_dies_with_its_client() {
    let folder = Folder::new();
    let (mut near, far) = UnixStream::pair().unwrap();
    let sandbox = folder.sandbox();
    let server = thread::spawn(move || server::serve(far, &sandbox));
    let start = client::start(vec!["-c".into(), "echo started; exec sleep 60".into()], std::iter::empty(), "");
    let begun = Instant::now();

    wire::write(&mut near, Kind::Start, &serde_json::to_vec(&start).unwrap()).unwrap();

    assert_eq!(wire::read(&mut near).unwrap().unwrap(), (Kind::Output, b"started\n".to_vec()));

    drop(near);

    assert!(server.join().unwrap().unwrap_err().to_string().contains("the client left"));
    assert!(begun.elapsed() < Duration::from_secs(20));
    assert_eq!(fs::read_dir(folder.works()).unwrap().count(), 0);
}
