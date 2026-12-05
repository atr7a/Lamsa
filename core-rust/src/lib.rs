use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RepoSymbolEntry {
    pub relative_path: String,
    pub symbols: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SearchHit {
    pub relative_path: String,
    pub line_number: u32,
    pub line_preview: String,
}

const IGNORED_DIRS: &[&str] = &[
    ".git",
    ".gradle",
    ".lamsa-checkpoints",
    ".ssh",
    ".venv",
    "__pycache__",
    "build",
    "dist",
    "node_modules",
    "target",
];

fn is_ignored_dir(name: &str) -> bool {
    IGNORED_DIRS.contains(&name)
}

fn collect_files(root: &Path, current: &Path, max_files: usize, out: &mut Vec<PathBuf>) {
    if out.len() >= max_files {
        return;
    }
    let entries = match fs::read_dir(current) {
        Ok(e) => e,
        Err(_) => return,
    };
    let mut paths: Vec<PathBuf> = entries.filter_map(|e| e.ok().map(|x| x.path())).collect();
    paths.sort();

    for path in paths {
        if out.len() >= max_files {
            break;
        }
        if path.is_dir() {
            if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                if !is_ignored_dir(name) {
                    collect_files(root, &path, max_files, out);
                }
            }
        } else if path.is_file() {
            out.push(path);
        }
    }
}

fn extract_symbols(content: &str) -> Vec<String> {
    let mut symbols = Vec::new();
    for line in content.lines() {
        let trimmed = line.trim();
        let is_decl = trimmed.starts_with("class ")
            || trimmed.starts_with("data class ")
            || trimmed.starts_with("object ")
            || trimmed.starts_with("interface ")
            || trimmed.starts_with("enum class ")
            || trimmed.starts_with("fun ")
            || trimmed.starts_with("pub fn ")
            || trimmed.starts_with("fn ")
            || trimmed.starts_with("pub struct ")
            || trimmed.starts_with("struct ")
            || trimmed.starts_with("def ");
        if is_decl {
            let preview: String = trimmed.chars().take(120).collect();
            symbols.push(preview);
        }
    }
    symbols
}

/// Builds a lightweight structural Repo-Map across a bound POSIX workspace.
/// Ready to be upgraded to full Tree-sitter AST queries via `lamsa_core.udl`.
pub fn build_repo_map(root_path: &str, max_files: u32) -> Vec<RepoSymbolEntry> {
    let root = Path::new(root_path);
    let mut files = Vec::new();
    collect_files(root, root, max_files as usize, &mut files);

    let mut result = Vec::new();
    for file in files {
        if let Ok(content) = fs::read_to_string(&file) {
            let symbols = extract_symbols(&content);
            if !symbols.is_empty() {
                let rel = file
                    .strip_prefix(root)
                    .unwrap_or(&file)
                    .to_string_lossy()
                    .replace('\\', "/");
                result.push(RepoSymbolEntry {
                    relative_path: rel,
                    symbols,
                });
            }
        }
    }
    result
}

/// Fast case-insensitive workspace search respecting default ignored directories.
pub fn search_workspace(root_path: &str, query: &str, max_results: u32) -> Vec<SearchHit> {
    if query.trim().is_empty() || max_results == 0 {
        return Vec::new();
    }
    let root = Path::new(root_path);
    let needle = query.to_lowercase();
    let mut files = Vec::new();
    collect_files(root, root, 2_000, &mut files);

    let mut hits = Vec::new();
    for file in files {
        if hits.len() >= max_results as usize {
            break;
        }
        if let Ok(content) = fs::read_to_string(&file) {
            let rel = file
                .strip_prefix(root)
                .unwrap_or(&file)
                .to_string_lossy()
                .replace('\\', "/");
            for (idx, line) in content.lines().enumerate() {
                if line.to_lowercase().contains(&needle) {
                    hits.push(SearchHit {
                        relative_path: rel.clone(),
                        line_number: (idx + 1) as u32,
                        line_preview: line.trim().chars().take(160).collect(),
                    });
                    if hits.len() >= max_results as usize {
                        break;
                    }
                }
            }
        }
    }
    hits
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn make_temp_dir(prefix: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let dir = std::env::temp_dir().join(format!("lamsa_core_{}_{}", prefix, nanos));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn builds_repo_map_and_skips_ignored_dirs() {
        let root = make_temp_dir("map");
        fs::create_dir_all(root.join("src")).unwrap();
        fs::create_dir_all(root.join("node_modules")).unwrap();
        fs::write(
            root.join("src/Main.kt"),
            "class LamsaEngine {\n    fun run() = Unit\n}\n",
        )
        .unwrap();
        fs::write(root.join("node_modules/bad.kt"), "class Ignored {}\n").unwrap();

        let map = build_repo_map(root.to_str().unwrap(), 100);
        assert_eq!(map.len(), 1);
        assert_eq!(map[0].relative_path, "src/Main.kt");
        assert_eq!(map[0].symbols.len(), 2);

        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn searches_workspace_case_insensitively() {
        let root = make_temp_dir("search");
        fs::write(root.join("App.kt"), "val title = \"Lamsa Sovereign\"\n").unwrap();

        let hits = search_workspace(root.to_str().unwrap(), "sovereign", 10);
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].relative_path, "App.kt");
        assert_eq!(hits[0].line_number, 1);

        let _ = fs::remove_dir_all(&root);
    }
}
