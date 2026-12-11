use std::sync::Mutex;
use std::time::Instant;

use once_cell::sync::Lazy;

struct Trace {
    start: Option<Instant>,
    marks: Vec<(&'static str, u128)>,
}

static TRACE: Lazy<Mutex<Trace>> = Lazy::new(|| {
    Mutex::new(Trace {
        start: None,
        marks: Vec::new(),
    })
});

/// 开流耗时的分段记录。与 Kotlin 侧的 `UsbdacTiming` 同义，但这一份在 native 里，
/// 用来切开 Rust 内部那几段"看不见的等待"。
pub fn mark(name: &'static str) {
    if let Ok(mut trace) = TRACE.lock() {
        let base = *trace.start.get_or_insert_with(Instant::now);
        let micros = base.elapsed().as_micros();
        trace.marks.push((name, micros));
    }
}

pub fn take() -> String {
    let Ok(mut trace) = TRACE.lock() else {
        return String::new();
    };
    let marks = std::mem::take(&mut trace.marks);
    trace.start = None;
    let mut out = String::new();
    let mut prev = 0u128;
    for (name, at) in marks {
        out.push_str(name);
        out.push('=');
        out.push_str(&((at - prev) / 1000).to_string());
        out.push_str("ms ");
        prev = at;
    }
    out
}
