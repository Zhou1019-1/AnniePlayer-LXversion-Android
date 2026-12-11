use std::time::Instant;
use umcrypto::format;

const ENC: &[u8] = include_bytes!("fixtures/qmc_head_enc.bin");
const EKEY: &[u8] = include_bytes!("fixtures/qmc_head.ekey");

#[test]
fn throughput() {
    let ekey = String::from_utf8(EKEY.to_vec()).unwrap();
    let probe = r#"{"format":"qmc2","footerSize":0}"#;
    let decoder = format::open(probe, Some(ekey.trim())).expect("open");

    let total: usize = 64 * 1024 * 1024;
    let mut buffer = vec![0u8; total];
    let mut filled = 0usize;
    while filled < total {
        let n = ENC.len().min(total - filled);
        buffer[filled..filled + n].copy_from_slice(&ENC[..n]);
        filled += n;
    }

    let started = Instant::now();
    let mut offset = 0usize;
    let chunk = 64 * 1024;
    while offset < total {
        let n = chunk.min(total - offset);
        decoder.decrypt(&mut buffer[offset..offset + n], offset as u64);
        offset += n;
    }
    let elapsed = started.elapsed();
    let mb = total as f64 / (1024.0 * 1024.0);
    println!(
        "decrypted {:.0} MiB in {:.3} ms -> {:.0} MiB/s",
        mb,
        elapsed.as_secs_f64() * 1000.0,
        mb / elapsed.as_secs_f64()
    );
}
