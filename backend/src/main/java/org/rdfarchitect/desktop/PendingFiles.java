/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 *
 */

package org.rdfarchitect.desktop;

import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pending files: workspace files the operating system asked the desktop app to open, kept until a
 * window has opened them. The launcher registers a file and opens a window that names its id.
 */
@Component
@Profile("desktop")
public class PendingFiles {

    public record PendingFile(String id, Path path) {

        public String fileName() {
            var name = path.getFileName();
            return name == null ? "" : name.toString();
        }
    }

    private final Map<String, PendingFile> files = new ConcurrentHashMap<>();

    /**
     * Registers a workspace file to open. Follows symbolic links first, so that a link named like a
     * workspace file cannot point at another file.
     *
     * @throws IllegalArgumentException if it is not a readable workspace file
     */
    public PendingFile add(Path file) {
        Path path;
        try {
            path = file.toAbsolutePath().toRealPath();
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read " + file, e);
        }
        var name = path.getFileName();
        if (name == null
                || !name.toString()
                        .toLowerCase(Locale.ROOT)
                        .endsWith(WorkspaceArchiveFormat.FILE_EXTENSION)) {
            throw new IllegalArgumentException("Not a workspace file: " + file);
        }
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new IllegalArgumentException("Cannot read " + file);
        }
        var pendingFile = new PendingFile(UUID.randomUUID().toString(), path);
        files.put(pendingFile.id(), pendingFile);
        return pendingFile;
    }

    public Optional<PendingFile> get(String id) {
        return Optional.ofNullable(id).map(files::get);
    }

    public Optional<PendingFile> remove(String id) {
        return Optional.ofNullable(id).map(files::remove);
    }
}
