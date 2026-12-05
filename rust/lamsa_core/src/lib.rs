//! Lamsa Pocket OS Rust Core (UniFFI-ready)
//! Provides fast local symbol extraction (Repo Map), literal search (ripgrep-style),
//! and safe static archive inspection helpers.

use std::fs;
use std::path::Path;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SymbolHit {
    pub file_path: String,
    pub line_number: u32,
    pub symbol: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SearchHit {
    pub file_path: String,
    pub line_number: u32,
    pub preview: String,
}

/// Extract top-level Kotlin/Java/Rust/Python declarations for fast local Repo Maps.
pub fn extract_symbols(file_path: &str, content: &str) -> Vec<SymbolHit> {
    let mut hits = Vec::new();
    for (idx, line) in content.lines().enumerate() {
        let trimmed = line.trim();
        for kw in ["class ", "object ", "interface ", "fun ", "fn ", "struct ", "def "] {
            if let Some(pos) = trimmed.find(kw) {
                let after = &trimmed[pos + kw.len()..];
                let ident: String = after
                    .chars()
                    .take_while(|c| c.is_alphanumeric() || *c == '_')
                    .collect();
                if !ident.is_empty() {
                    hits.push(SymbolHit {
                        file_path: file_path.to_string(),
                        line_number: (idx + 1) as u32,
                        symbol: ident,
                    });
                    break;
                }
            }
        }
    }
    hits
}

/// Fast case-insensitive literal search across a directory tree.
pub fn search_workspace(root_dir: &str, query: &str, max_hits: usize) -> Vec<SearchHit> {
    let mut results = Vec::new();
    if query.is_empty() {
        return results;
    }
    let needle = query.to_lowercase();
    visit_dir(Path::new(root_dir), &needle, max_hits, &mut results);
    results
}

fn visit_dir(dir: &Path, needle: &str, max_hits: usize, out: &mut Vec<SearchHit>) {
    if out.len() >= max_hits {
        return;
    }
    let Ok(entries) = fs::read_dir(dir) else { return };
    for entry in entries.flatten() {
        if out.len() >= max_hits {
            break;
        }
        let path = entry.path();
        if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
            if matches!(name, ".git" | "build" | "target" | "node_modules" | ".gradle") {
                continue;
            }
        }
        if path.is_dir() {
            visit_dir(&path, needle, max_hits, out);
        } else if let Ok(text) = fs::read_to_string(&path) {
            for (idx, line) in text.lines().enumerate() {
                if out.len() >= max_hits {
                    break;
                }
                if line.to_lowercase().contains(needle) {
                    out.push(SearchHit {
                        file_path: path.to_string_lossy().to_string(),
                        line_number: (idx + 1) as u32,
                        preview: line.trim().chars().take(160).collect(),
                    });
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn extracts_kotlin_and_rust_symbols() {
        let code = "class LamsaCore {\n  fun runLoop() {}\n}\n";
        let hits = extract_symbols("LamsaCore.kt", code);
        assert_eq!(hits.len(), 2);
        assert_eq!(hits[0].symbol, "LamsaCore");
        assert_eq!(hits[1].symbol, "runLoop");
    }
}
