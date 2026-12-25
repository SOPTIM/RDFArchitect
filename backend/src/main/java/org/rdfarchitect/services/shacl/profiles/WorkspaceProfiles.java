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

package org.rdfarchitect.services.shacl.profiles;

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import org.rdfarchitect.api.dto.shacl.ProfileDTO;
import org.rdfarchitect.api.dto.shacl.ProfileDTO.NamedFileDTO;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.models.cim.data.dto.facade.header.CIMProfileHeaders;
import org.rdfarchitect.shacl.profile.Profile;
import org.rdfarchitect.shacl.profile.ProfileReader;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Matches the profiles of a workspace's PROF files with its schemas and constraints files. Nothing
 * of it is stored: a schema belongs to a profile by its version IRI, a file by its name.
 */
@Slf4j
@UtilityClass
public class WorkspaceProfiles {

    /** The extensions of the files the import converts to Turtle. */
    private static final Pattern CONVERTED_EXTENSION =
            Pattern.compile("\\.(rdf|xml|owl|nt)$", Pattern.CASE_INSENSITIVE);

    /** What decoding puts in place of bytes that are not UTF-8. */
    private static final char REPLACEMENT_CHARACTER = '\uFFFD';

    private record DescribedProfile(ConstraintsFile profFile, Profile profile) {}

    /**
     * Returns the profiles of a workspace.
     *
     * @param transaction a transaction on the workspace
     * @param schemaNames the schemas to match with the profiles
     * @return the profiles, ordered by token
     */
    public List<ProfileDTO> of(WorkspaceTransaction transaction, Collection<String> schemaNames) {
        var described = describedProfiles(transaction);
        if (described.isEmpty()) {
            return List.of();
        }
        var schemasByVersionIri = schemasByVersionIri(transaction, schemaNames);
        var fileIds =
                transaction.constraintsFiles().values().stream()
                        .collect(
                                Collectors.toMap(
                                        ConstraintsFile::getName,
                                        ConstraintsFile::getId,
                                        (first, _) -> first));
        return described.stream()
                .map(
                        entry ->
                                new ProfileDTO(
                                        Objects.requireNonNullElse(
                                                entry.profile().token(),
                                                entry.profFile().getName()),
                                        entry.profFile().getId(),
                                        entry.profile().versionIris().stream()
                                                .map(schemasByVersionIri::get)
                                                .filter(Objects::nonNull)
                                                .flatMap(List::stream)
                                                .distinct()
                                                .sorted()
                                                .toList(),
                                        entry.profile().rolesByFileName().entrySet().stream()
                                                .map(file -> namedFile(file, fileIds))
                                                .sorted(Comparator.comparing(NamedFileDTO::name))
                                                .toList()))
                .sorted(Comparator.comparing(ProfileDTO::token))
                .toList();
    }

    /**
     * Returns the files that apply to a schema.
     *
     * @param transaction a transaction on the workspace
     * @param schemaName the schema
     * @return the tokens of the schema's profiles that name a file, by the id of the file
     */
    public Map<UUID, List<String>> tokensByFile(
            WorkspaceTransaction transaction, String schemaName) {
        var tokens = new HashMap<UUID, List<String>>();
        for (var profile : of(transaction, List.of(schemaName))) {
            if (profile.schemaNames().isEmpty()) {
                continue;
            }
            for (var file : profile.files()) {
                if (file.fileId() == null) {
                    continue;
                }
                var ofFile = tokens.computeIfAbsent(file.fileId(), _ -> new ArrayList<>());
                if (!ofFile.contains(profile.token())) {
                    ofFile.add(profile.token());
                }
            }
        }
        return tokens;
    }

    private List<DescribedProfile> describedProfiles(WorkspaceTransaction transaction) {
        return transaction.constraintsFiles().values().stream()
                .filter(ConstraintsFile::isProfFile)
                .sorted(Comparator.comparing(ConstraintsFile::getName))
                .flatMap(
                        file ->
                                profilesOf(transaction, file).stream()
                                        .map(profile -> new DescribedProfile(file, profile)))
                .toList();
    }

    /**
     * Returns the profiles of one file, none if it cannot be read, so that the others still count.
     */
    private List<Profile> profilesOf(WorkspaceTransaction transaction, ConstraintsFile file) {
        try {
            return ProfileReader.read(transaction.constraintsGraph(file));
        } catch (RuntimeException e) {
            log.warn("Skipped the PROF file '{}'.", file.getName(), e);
            return List.of();
        }
    }

    private Map<String, List<String>> schemasByVersionIri(
            WorkspaceTransaction transaction, Collection<String> schemaNames) {
        var schemas = new HashMap<String, List<String>>();
        for (var schemaName : schemaNames) {
            CIMProfileHeaders.of(transaction.graph(schemaName).getRdfGraph())
                    .getVersionIris()
                    .forEach(
                            iri ->
                                    schemas.computeIfAbsent(iri, _ -> new ArrayList<>())
                                            .add(schemaName));
        }
        return schemas;
    }

    /** Finds the file by the name as written in the artifact IRI, then by the decoded name. */
    private NamedFileDTO namedFile(
            Map.Entry<String, Set<String>> named, Map<String, UUID> fileIds) {
        var written = named.getKey();
        var decoded = percentDecoded(written);
        var roles = List.copyOf(named.getValue());
        var fileId = fileIdOf(written, fileIds);
        return fileId != null
                ? new NamedFileDTO(written, roles, fileId)
                : new NamedFileDTO(decoded, roles, fileIdOf(decoded, fileIds));
    }

    /** Finds a file by its exact name, or by the name the import gives it if it converts it. */
    private UUID fileIdOf(String name, Map<String, UUID> fileIds) {
        var fileId = fileIds.get(name);
        return fileId != null
                ? fileId
                : fileIds.get(CONVERTED_EXTENSION.matcher(name).replaceFirst(".ttl"));
    }

    /** Decodes a name from an IRI, which cannot hold a space. Keeps a name that is not encoded. */
    private String percentDecoded(String name) {
        try {
            var decoded = UriUtils.decode(name, StandardCharsets.UTF_8);
            return decoded.indexOf(REPLACEMENT_CHARACTER) < 0 ? decoded : name;
        } catch (IllegalArgumentException _) {
            return name;
        }
    }
}
