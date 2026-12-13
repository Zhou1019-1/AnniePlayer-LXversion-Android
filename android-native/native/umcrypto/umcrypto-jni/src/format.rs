use serde_json::{json, Value};
use umc_qmc::QMCv2Cipher;

pub const FORMAT_QMC: &str = "qmc2";

pub struct Probe {
    pub format: String,
    pub footer_size: u64,
    pub plain_len: u64,
    pub ekey: Option<String>,
    pub suspected: bool,
}

const PLAIN_MAGICS: [&[u8]; 11] = [
    b"fLaC",
    b"ID3",
    b"OggS",
    b"RIFF",
    b"FORM",
    b"FRM8",
    b"DSD ",
    b"MAC ",
    b"wvpk",
    b"TTA1",
    b"MPCK",
];

pub fn head_is_plain_audio(head: &[u8]) -> bool {
    if head.len() >= 8 && &head[4..8] == b"ftyp" {
        return true;
    }
    if head.len() >= 2 && head[0] == 0xFF && (head[1] & 0xE0) == 0xE0 {
        return true;
    }
    PLAIN_MAGICS
        .iter()
        .any(|m| head.len() >= m.len() && &head[..m.len()] == *m)
}

pub fn probe(head: &[u8], tail: &[u8], total: u64) -> Option<Probe> {
    if let Ok(Some(metadata)) = umc_qmc::footer::from_byte_slice(tail) {
        let footer_size = metadata.size as u64;
        return Some(Probe {
            format: FORMAT_QMC.to_string(),
            footer_size,
            plain_len: total.saturating_sub(footer_size),
            ekey: metadata.ekey,
            suspected: true,
        });
    }
    if head.is_empty() {
        return None;
    }
    if head_is_plain_audio(head) {
        return None;
    }
    Some(Probe {
        format: FORMAT_QMC.to_string(),
        footer_size: 0,
        plain_len: total,
        ekey: None,
        suspected: true,
    })
}

pub fn probe_json(p: &Probe) -> String {
    json!({
        "format": p.format,
        "footerSize": p.footer_size,
        "plainLen": p.plain_len,
        "ekey": p.ekey,
        "embeddedKey": p.ekey.is_some(),
        "suspected": p.suspected,
    })
    .to_string()
}

pub enum Decoder {
    Qmc(QMCv2Cipher),
}

impl Decoder {
    pub fn decrypt(&self, buf: &mut [u8], offset: u64) {
        match self {
            Decoder::Qmc(cipher) => cipher.decrypt(buf, offset as usize),
        }
    }
}

fn ekey_of(probe: &Value) -> Option<String> {
    probe
        .get("ekey")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
}

pub fn open(probe_json: &str, ekey_override: Option<&str>) -> Result<Decoder, String> {
    let probe: Value = serde_json::from_str(probe_json).map_err(|e| format!("probe json: {e}"))?;
    let format = probe
        .get("format")
        .and_then(Value::as_str)
        .unwrap_or(FORMAT_QMC);
    let override_key = ekey_override
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    match format {
        FORMAT_QMC | "qmc" | "qmc1" => {
            let ekey = override_key
                .or_else(|| ekey_of(&probe))
                .ok_or_else(|| "qmc: ekey is required (footer has none)".to_string())?;
            let cipher =
                QMCv2Cipher::new_from_ekey(ekey.as_bytes()).map_err(|e| format!("qmc ekey: {e}"))?;
            Ok(Decoder::Qmc(cipher))
        }
        other => Err(format!("unsupported format: {other}")),
    }
}

pub fn formats_json() -> String {
    json!({
        "formats": [FORMAT_QMC],
        "version": env!("CARGO_PKG_VERSION"),
    })
    .to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    const ENC: &[u8] = include_bytes!("../tests/fixtures/qmc_head_enc.bin");
    const DEC: &[u8] = include_bytes!("../tests/fixtures/qmc_head_dec.bin");
    const EKEY: &[u8] = include_bytes!("../tests/fixtures/qmc_head.ekey");

    fn ekey_text() -> String {
        String::from_utf8(EKEY.to_vec()).unwrap().trim().to_string()
    }

    #[test]
    fn plain_audio_is_not_flagged() {
        assert!(head_is_plain_audio(b"fLaC\0\0\0\x2a"));
        assert!(head_is_plain_audio(b"ID3\x03\0\0\0"));
        assert!(head_is_plain_audio(b"\0\0\0\x20ftypM4A "));
        assert!(head_is_plain_audio(&[0xFF, 0xFB, 0x90, 0x64]));
        assert!(!head_is_plain_audio(ENC));
    }

    #[test]
    fn probe_detects_suspected_qmc_without_footer() {
        let head = &ENC[..16];
        let tail = &ENC[ENC.len().saturating_sub(1024)..];
        let p = probe(head, tail, ENC.len() as u64).expect("should be suspected");
        assert_eq!(p.format, FORMAT_QMC);
        assert_eq!(p.footer_size, 0);
        assert!(p.ekey.is_none());
    }

    #[test]
    fn probe_returns_none_for_plain_audio() {
        assert!(probe(&DEC[..16], &DEC[DEC.len() - 64..], DEC.len() as u64).is_none());
    }

    #[test]
    fn decrypt_matches_reference_bytes() {
        let probe_json = json!({"format": FORMAT_QMC, "footerSize": 0, "ekey": null}).to_string();
        let decoder = open(&probe_json, Some(ekey_text().as_str())).expect("open");
        let mut buf = ENC.to_vec();
        decoder.decrypt(&mut buf, 0);
        assert_eq!(buf, DEC.to_vec(), "decrypted bytes must equal reference");
    }

    #[test]
    fn decrypt_at_offset_matches_reference_slice() {
        let probe_json = json!({"format": FORMAT_QMC, "footerSize": 0}).to_string();
        let decoder = open(&probe_json, Some(ekey_text().as_str())).expect("open");
        let offset = 16_384usize;
        let mut buf = ENC[offset..offset + 4096].to_vec();
        decoder.decrypt(&mut buf, offset as u64);
        assert_eq!(buf, DEC[offset..offset + 4096].to_vec());
    }

    #[test]
    fn missing_ekey_is_an_error() {
        let probe_json = json!({"format": FORMAT_QMC, "footerSize": 0, "ekey": null}).to_string();
        assert!(open(&probe_json, None).is_err());
    }

    #[test]
    fn embedded_ekey_from_probe_is_used() {
        let probe_json = json!({"format": FORMAT_QMC, "footerSize": 0, "ekey": ekey_text()}).to_string();
        let decoder = open(&probe_json, None).expect("open with embedded ekey");
        let mut buf = ENC[..256].to_vec();
        decoder.decrypt(&mut buf, 0);
        assert_eq!(buf, DEC[..256].to_vec());
    }
}
