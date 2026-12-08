//! luna-mornye: the sidecar that lets Luna Android use the Mornye backend.
//!
//! It is a thin JSON-lines bridge over Mornye's desktop C ABI (`mornye_init`, `mornye_call`,
//! `mornye_cancel`, `mornye_subscribe`).

use base64::Engine as _;
use serde_json::{Value, json};
use std::io::{BufRead, Write};

const MORNYE_REV: &str = "299321ddaf145a60f985af6993b9b5e2b6038601";
const MORNYE_APP_VERSION: &str = "5.5.1";

fn main() {
    let arg = std::env::args().nth(1).unwrap_or_default();
    match arg.as_str() {
        "--version" => println!(
            "luna-mornye {} (mornye {})",
            env!("CARGO_PKG_VERSION"),
            &MORNYE_REV[..7]
        ),
        "--methods" => println!("{}", json!(mornye_desktop::implemented_methods())),
        "rpc" => rpc(),
        _ => {
            eprintln!("usage: luna-mornye --version | --methods | rpc");
            std::process::exit(2);
        }
    }
}

fn emit(line: &Value) {
    let mut out = std::io::stdout().lock();
    let _ = writeln!(out, "{line}");
    let _ = out.flush();
}

fn reply_line(id: u64, kind: i32, bytes: &[u8]) -> Value {
    if kind == mornye_desktop::kind::BINARY_RESULT {
        return json!({"id": id, "kind": kind, "b64": base64::engine::general_purpose::STANDARD.encode(bytes)});
    }
    let data = if bytes.is_empty() {
        Value::Null
    } else {
        serde_json::from_slice::<Value>(bytes)
            .unwrap_or_else(|_| Value::String(String::from_utf8_lossy(bytes).into_owned()))
    };
    json!({"id": id, "kind": kind, "data": data})
}

extern "C" fn on_callback(id: u64, kind: i32, data: *const u8, len: usize) {
    let bytes = if data.is_null() || len == 0 {
        Vec::new()
    } else {
        // SAFETY: Mornye passes a buffer of exactly `len` bytes that stays valid until mornye_free.
        let copy = unsafe { std::slice::from_raw_parts(data, len) }.to_vec();
        // SAFETY: the pointer and length come from this callback and are freed exactly once.
        unsafe { mornye_desktop::mornye_free(data as *mut u8, len) };
        copy
    };
    emit(&reply_line(id, kind, &bytes));
}

static INITIALIZED: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

fn handle(line: &str) -> Result<(), String> {
    let line = line.trim_start_matches('\u{feff}');
    let request: Value = serde_json::from_str(line).map_err(|e| format!("not JSON: {e}"))?;
    let op = request["op"].as_str().unwrap_or("");
    if op != "init" && !INITIALIZED.load(std::sync::atomic::Ordering::SeqCst) {
        return Err(format!("{op} before init"));
    }
    match op {
        "init" => {
            if !request["config"].is_object() {
                return Err("init needs a config object".into());
            }
            INITIALIZED.store(true, std::sync::atomic::Ordering::SeqCst);
            let mut cfg = request["config"].clone();
            if let Some(obj) = cfg.as_object_mut() {
                obj.insert("app_version".into(), json!(MORNYE_APP_VERSION));
            }
            let config = cfg.to_string();
            // SAFETY: pointer and length describe a live String for the duration of the call.
            unsafe {
                mornye_desktop::mornye_init(Some(on_callback), config.as_ptr(), config.len())
            };
            emit(&json!({"id": 0, "kind": "ready"}));
        }
        "call" => {
            let id = request["id"].as_u64().ok_or("call needs a numeric id")?;
            let method = request["method"].as_str().ok_or("call needs a method")?;
            if id == 0 {
                return Err("id 0 is reserved for pushed events".into());
            }
            let method = std::ffi::CString::new(method).map_err(|_| "method contains NUL")?;
            let args = match &request["args"] {
                Value::Null => String::new(),
                args => args.to_string(),
            };
            // SAFETY: all pointers describe live, correctly sized buffers for the duration of the call.
            unsafe {
                mornye_desktop::mornye_call(
                    id,
                    method.as_ptr(),
                    args.as_ptr(),
                    args.len(),
                    std::ptr::null(),
                    0,
                )
            };
        }
        "cancel" => mornye_desktop::mornye_cancel(request["id"].as_u64().ok_or("cancel needs an id")?),
        "subscribe" => mornye_desktop::mornye_subscribe(kind_of(&request)?),
        "unsubscribe" => mornye_desktop::mornye_unsubscribe(kind_of(&request)?),
        _ => return Err(format!("unknown op: {op}")),
    }
    Ok(())
}

fn kind_of(request: &Value) -> Result<i32, String> {
    request["kind"]
        .as_i64()
        .and_then(|k| i32::try_from(k).ok())
        .ok_or_else(|| "needs a numeric kind".to_string())
}

fn rejection(line: &str, message: String) -> Value {
    let request: Value = serde_json::from_str(line.trim_start_matches('\u{feff}')).unwrap_or(Value::Null);
    match request["id"].as_u64() {
        Some(id) if id != 0 && request["op"] == "call" => {
            json!({"id": id, "kind": mornye_desktop::kind::ERROR, "data": {"code": "bad_request", "message": message, "details": null}})
        }
        _ => json!({"id": 0, "kind": "bad_request", "data": message}),
    }
}

fn rpc() {
    let mut input = std::io::stdin().lock();
    let mut buffer = Vec::new();
    loop {
        buffer.clear();
        match input.read_until(b'\n', &mut buffer) {
            Ok(0) | Err(_) => break,
            Ok(_) => {}
        }
        let line = String::from_utf8_lossy(&buffer);
        let line = line.trim_matches(|c: char| c.is_whitespace() || c == '\u{feff}');
        if line.is_empty() {
            continue;
        }
        if let Err(message) = handle(line) {
            emit(&rejection(line, message));
        }
    }
    std::process::exit(0);
}
