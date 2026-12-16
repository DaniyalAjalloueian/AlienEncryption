//! Folder -> stored (uncompressed) ZIP, written to a file so large folders never sit in memory.

use crate::error::{CoreError, Result};
use std::fs::File;
use std::io::{self, BufWriter, Write};
use std::path::Path;
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipWriter};

/// Total size in bytes of all files below `dir`.
pub fn folder_size(dir: &Path) -> io::Result<u64> {
    let mut n = 0;
    for e in std::fs::read_dir(dir)? {
        let e = e?;
        let m = e.metadata()?;
        n += if m.is_dir() { folder_size(&e.path())? } else { m.len() };
    }
    Ok(n)
}

pub fn count_files(dir: &Path) -> io::Result<usize> {
    let mut n = 0;
    for e in std::fs::read_dir(dir)? {
        let e = e?;
        n += if e.metadata()?.is_dir() { count_files(&e.path())? } else { 1 };
    }
    Ok(n)
}

fn add_dir<W: Write + io::Seek>(zw: &mut ZipWriter<W>, dir: &Path, prefix: &str) -> Result<()> {
    let mut entries: Vec<_> = std::fs::read_dir(dir)?.collect::<io::Result<_>>()?;
    entries.sort_by_key(|e| e.file_name());
    for e in entries {
        let name = format!("{prefix}/{}", e.file_name().to_string_lossy());
        if e.metadata()?.is_dir() {
            add_dir(zw, &e.path(), &name)?;
        } else {
            let opts = SimpleFileOptions::default().compression_method(CompressionMethod::Stored).large_file(true);
            zw.start_file(name, opts).map_err(|e| CoreError::Io(e.to_string()))?;
            io::copy(&mut File::open(e.path())?, zw)?;
        }
    }
    Ok(())
}

/// Packs `dir` (root entry = the folder's own name) into `dest`.
pub fn zip_folder(dir: &Path, dest: &Path) -> Result<()> {
    let root = dir.file_name().map(|s| s.to_string_lossy().into_owned()).unwrap_or_else(|| "folder".into());
    let mut zw = ZipWriter::new(BufWriter::new(File::create(dest)?));
    add_dir(&mut zw, dir, &root)?;
    zw.finish().map_err(|e| CoreError::Io(e.to_string()))?.flush()?;
    Ok(())
}
