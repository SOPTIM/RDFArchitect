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

package org.rdfarchitect.services.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.services.update.graph.ImportJobUseCase;
import org.rdfarchitect.services.update.graph.InMemoryMultipartFile;

import java.net.URI;
import java.util.List;
import java.util.UUID;

class ImportWorkspaceFromGitServiceTest {

    private static final String URL = "https://git.example.com/profiles.git";
    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";

    private DatabasePort databasePort;
    private ImportJobUseCase importJobUseCase;
    private ImportWorkspaceFromGitService service;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        importJobUseCase = mock(ImportJobUseCase.class);
        var properties = new GitImportProperties();
        var folderReader =
                new GitFolderReader(properties) {
                    @Override
                    public GitFolder read(
                            URI repositoryUrl, String branch, String path, String token) {
                        return new GitFolder(
                                "main",
                                "rdfs",
                                COMMIT,
                                List.of(
                                        new InMemoryMultipartFile(
                                                "Equipment.rdf",
                                                "Equipment.rdf",
                                                "application/rdf+xml",
                                                new byte[0])));
                    }
                };
        service =
                new ImportWorkspaceFromGitService(
                        new GitRepositoryUrls(properties),
                        folderReader,
                        databasePort,
                        importJobUseCase);
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void importWorkspaceFromGit_newWorkspace_remembersWhereItCameFrom() {
        when(importJobUseCase.startImport(eq("profiles"), anyList(), any()))
                .thenReturn(UUID.randomUUID());

        service.importWorkspaceFromGit("profiles", request());

        assertThat(databasePort.getGitLink("profiles"))
                .isEqualTo(new GitLink(URL, "main", "rdfs", COMMIT));
    }

    private static GitImportRequestDTO request() {
        return new GitImportRequestDTO(URL, "", "rdfs", "secret-token");
    }
}
