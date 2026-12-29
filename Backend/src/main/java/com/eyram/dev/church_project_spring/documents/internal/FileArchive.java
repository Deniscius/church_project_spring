package com.eyram.dev.church_project_spring.documents.internal;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Copie durable des fichiers, écrite dans la même transaction que la demande qui les utilise. */
@Repository
@RequiredArgsConstructor
public class FileArchive {
    private final JdbcTemplate jdbc;

    public void save(String path, byte[] content) {
        jdbc.update("INSERT INTO stored_file(path,content) VALUES (?,?)", path, content);
    }

    public Optional<byte[]> find(String path) {
        return jdbc.query("SELECT content FROM stored_file WHERE path=?", (row, n) -> row.getBytes(1), path)
                .stream().findFirst();
    }

    public void delete(String path) {
        jdbc.update("DELETE FROM stored_file WHERE path=?", path);
    }
}
