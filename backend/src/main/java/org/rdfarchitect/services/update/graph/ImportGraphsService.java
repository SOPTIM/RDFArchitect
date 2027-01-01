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

package org.rdfarchitect.services.update.graph;

import lombok.RequiredArgsConstructor;

import org.apache.commons.io.FileUtils;
import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.riot.Lang;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.SchemaNames;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.models.cim.CIMModifyingUtils;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.relations.model.properties.DerivedDomainUtils;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.rdf.graph.source.builder.implementations.GraphFileSourceBuilderImpl;
import org.rdfarchitect.services.ChangeDescriptions;
import org.rdfarchitect.services.shacl.files.ConstraintsFileService;
import org.rdfarchitect.services.update.graph.ImportProgressListener.Outcome;
import org.rdfarchitect.services.update.graph.ImportProgressListener.PlannedImport;
import org.rdfarchitect.services.update.graph.PrefixScanner.Content;
import org.rdfarchitect.services.update.graph.PrefixScanner.ScannedFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
@RequiredArgsConstructor
public class ImportGraphsService implements ImportGraphsUseCase {

    private static final Logger logger = LoggerFactory.getLogger(ImportGraphsService.class);

    private static final long MAX_ENTRY_SIZE = FileUtils.ONE_GB;
    private static final int MAX_ENTRIES = 1000;
    private static final String FALL_BACK_NAME = "graph";

    private final DatabasePort databasePort;

    @Override
    public ImportResult importGraphs(
            String workspaceName,
            List<MultipartFile> files,
            List<String> schemaNames,
            GraphImportListener listener) {
        var sources = planSources(files, schemaNames);
        listener.planned(
                sources.stream()
                        .flatMap(source -> source.plannedFiles().stream())
                        .map(PlannedFile::toPlannedImport)
                        .toList());

        var result = new ImportResult();
        var negotiation = negotiatePrefixes(workspaceName, sources, listener, result);

        var reservedSchemaNames = loadExistingSchemaNames(workspaceName);
        var parsed = new ArrayList<ParsedFile>();
        for (var source : sources) {
            importSource(result, parsed, source, reservedSchemaNames, listener, negotiation);
        }
        swapIn(result, workspaceName, parsed, negotiation.resolved(), listener);
        return result;
    }

    // -------------------------------------------------------------------------
    // Namespace prefixes
    // -------------------------------------------------------------------------

    /**
     * Finds the prefixes the import cannot store as they are and has them decided on before the
     * first file is written, which leaves the dataset untouched while the answer is pending. Files
     * the scan cannot read drop out here, before the question is asked rather than after it has
     * been answered.
     */
    private PrefixNegotiation negotiatePrefixes(
            String workspaceName,
            List<PlannedSource> sources,
            GraphImportListener listener,
            ImportResult result) {
        if (listener.isCancelled()) {
            return PrefixNegotiation.none();
        }
        listener.scanningPrefixes();
        var scanned = scan(sources);
        var unreadableIndices = failUnreadable(scanned, result, listener);

        var contents =
                scanned.stream()
                        .collect(
                                Collectors.toMap(
                                        scanResult -> scanResult.plannedFile().index(),
                                        scanResult -> scanResult.scanned().content()));
        // Constraints files are stored as text and keep the prefixes they declare.
        var readableSchemas =
                scanned.stream()
                        .map(ScanResult::scanned)
                        .filter(ScannedFile::readable)
                        .filter(file -> file.content().hasSchema())
                        .toList();
        var comparison =
                PrefixComparer.compare(loadExistingPrefixes(workspaceName), readableSchemas);
        var contested = comparison.stream().filter(PrefixComparison::contested).count();
        if (contested == 0) {
            return new PrefixNegotiation(ResolvedPrefixes.none(), unreadableIndices, contents);
        }
        logger.info(
                "Import into dataset \"{}\" contests {} namespace prefix(es).",
                workspaceName,
                contested);
        var resolved = listener.awaitResolvedPrefixes(comparison);
        return new PrefixNegotiation(resolved, unreadableIndices, contents);
    }

    /** Reports the files the scan could not parse and returns where they sit in the plan. */
    private Set<Integer> failUnreadable(
            List<ScanResult> scanned, ImportResult result, GraphImportListener listener) {
        var unreadableIndices = new HashSet<Integer>();
        for (var scanResult : scanned) {
            if (scanResult.scanned().readable()) {
                continue;
            }
            var plannedFile = scanResult.plannedFile();
            result.failedFileNames().add(plannedFile.fileName());
            listener.finished(plannedFile.index(), Outcome.FAILED, null);
            unreadableIndices.add(plannedFile.index());
        }
        return unreadableIndices;
    }

    /** Reads the prefixes of every planned file, zip entries included. */
    private List<ScanResult> scan(List<PlannedSource> sources) {
        var scanned = new ArrayList<ScanResult>();
        for (var source : sources) {
            if (source.unreadableReason() != null) {
                continue;
            }
            if (!source.zip()) {
                var plannedFile = source.plannedFiles().getFirst();
                scanned.add(
                        new ScanResult(
                                plannedFile,
                                PrefixScanner.scan(plannedFile.fileName(), source.file())));
                continue;
            }
            scanned.addAll(scanZipSource(source));
        }
        return scanned;
    }

    /**
     * The decisions say nothing about the files behind the point the scan stopped at, so those are
     * reported unreadable rather than left for a second pass to bind without anybody being asked.
     */
    private List<ScanResult> scanZipSource(PlannedSource source) {
        var scanned = new ArrayList<ScanResult>();
        var unreached =
                forEachZipEntry(
                        source,
                        "Unable to read all namespace prefixes of zip file '{}': {}",
                        (plannedFile, content) ->
                                scanned.add(
                                        new ScanResult(
                                                plannedFile,
                                                PrefixScanner.scan(
                                                        plannedFile.fileName(),
                                                        InMemoryMultipartFile.of(
                                                                plannedFile.fileName(),
                                                                content)))));
        unreached.forEach(plannedFile -> scanned.add(unscannable(plannedFile)));
        return scanned;
    }

    private ScanResult unscannable(PlannedFile plannedFile) {
        return new ScanResult(
                plannedFile,
                new ScannedFile(plannedFile.fileName(), Map.of(), false, Content.SCHEMA));
    }

    /**
     * Streams the graph files of an archive in the order they were planned in and hands each to
     * {@code process}. A stream that breaks ends the walk as much as one that simply runs out of
     * entries, so both passes over an archive have to know what they never got to see.
     *
     * @param failureMessage logged with the file name and the error when the walk breaks off
     * @return the planned files the walk did not get through, in order
     */
    private List<PlannedFile> forEachZipEntry(
            PlannedSource source, String failureMessage, ZipEntryProcessor process) {
        var plannedFiles = source.plannedFiles().iterator();
        PlannedFile inFlight = null;
        try (var zipInputStream = new ZipInputStream(source.file().getInputStream())) {
            ZipEntry entry;
            while (plannedFiles.hasNext() && (entry = zipInputStream.getNextEntry()) != null) {
                try {
                    if (!isImportableEntry(entry)) {
                        continue;
                    }
                    inFlight = plannedFiles.next();
                    process.accept(inFlight, zipInputStream);
                    inFlight = null;
                } finally {
                    zipInputStream.closeEntry();
                }
            }
        } catch (IOException | RuntimeException exception) {
            logger.warn(
                    failureMessage, source.file().getOriginalFilename(), exception.getMessage());
        }
        var unreached = new ArrayList<PlannedFile>();
        if (inFlight != null) {
            unreached.add(inFlight);
        }
        plannedFiles.forEachRemaining(unreached::add);
        return unreached;
    }

    /** What one pass over an archive does with a single graph file of it. */
    @FunctionalInterface
    private interface ZipEntryProcessor {

        void accept(PlannedFile plannedFile, InputStream content) throws IOException;
    }

    /**
     * The prefixes of the dataset, none when it does not exist yet and so collides with nothing.
     */
    private Map<String, String> loadExistingPrefixes(String workspaceName) {
        try {
            return Map.copyOf(databasePort.getPrefixMapping(workspaceName).getNsPrefixMap());
        } catch (RuntimeException _) {
            return Map.of();
        }
    }

    // -------------------------------------------------------------------------
    // Planning
    // -------------------------------------------------------------------------

    /**
     * Works out which graph files the upload will produce, before importing any of them, so that
     * progress can be reported against a known total. A zip archive contributes one entry per graph
     * file it holds; an archive that cannot be read contributes a single entry that fails right
     * away, leaving the other uploads unaffected.
     */
    private List<PlannedSource> planSources(List<MultipartFile> files, List<String> schemaNames) {
        var sources = new ArrayList<PlannedSource>();
        int index = 0;
        for (int i = 0; i < files.size(); i++) {
            var file = files.get(i);
            if (isZipFile(file)) {
                var source = planZipSource(file, index);
                index += source.plannedFiles().size();
                sources.add(source);
            } else {
                var fileName =
                        Objects.requireNonNullElse(file.getOriginalFilename(), FALL_BACK_NAME);
                var plannedFile =
                        new PlannedFile(
                                index++,
                                fileName,
                                getRequestedSchemaName(schemaNames, i),
                                file.getSize());
                sources.add(new PlannedSource(file, false, List.of(plannedFile), null));
            }
        }
        return sources;
    }

    private PlannedSource planZipSource(MultipartFile file, int firstIndex) {
        var plannedFiles = new ArrayList<PlannedFile>();
        var index = firstIndex;
        try (var zipInputStream = new ZipInputStream(file.getInputStream())) {
            ZipEntry entry;
            int entryCount = 0;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ENTRIES) {
                    throw new IOException("Zip file contains too many entries.");
                }
                if (entry.getSize() > MAX_ENTRY_SIZE) {
                    throw new IOException(
                            "Zip entry exceeds maximum allowed size: " + entry.getName());
                }
                if (isImportableEntry(entry)) {
                    plannedFiles.add(
                            new PlannedFile(index++, entry.getName(), null, entry.getSize()));
                } else if (!entry.isDirectory()) {
                    logger.warn(
                            "Skipping zip entry '{}' because it is not a supported file.",
                            entry.getName());
                }
                zipInputStream.closeEntry();
            }
        } catch (IOException | RuntimeException exception) {
            logger.warn(
                    "Unable to read zip file '{}': {}",
                    file.getOriginalFilename(),
                    exception.getMessage());
            return unreadableZipSource(file, firstIndex, exception.getMessage());
        }
        if (plannedFiles.isEmpty()) {
            // Reported as a failure of the archive itself: a zip that contributes nothing would
            // otherwise disappear from the progress without any hint of why.
            return unreadableZipSource(file, firstIndex, "Contains no supported graph file.");
        }
        return new PlannedSource(file, true, plannedFiles, null);
    }

    private PlannedSource unreadableZipSource(MultipartFile file, int index, String reason) {
        var fileName = Objects.requireNonNullElse(file.getOriginalFilename(), FALL_BACK_NAME);
        return new PlannedSource(
                file,
                true,
                List.of(new PlannedFile(index, fileName, null, file.getSize())),
                reason);
    }

    private boolean isImportableEntry(ZipEntry entry) {
        return !entry.isDirectory() && isGraphFile(entry.getName());
    }

    private String getRequestedSchemaName(List<String> schemaNames, int index) {
        if (schemaNames != null
                && schemaNames.size() > index
                && schemaNames.get(index) != null
                && !schemaNames.get(index).isBlank()) {
            return schemaNames.get(index);
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Importing
    // -------------------------------------------------------------------------

    private void importSource(
            ImportResult result,
            List<ParsedFile> parsed,
            PlannedSource source,
            Set<String> reservedSchemaNames,
            GraphImportListener listener,
            PrefixNegotiation negotiation) {
        if (source.unreadableReason() != null) {
            failRemaining(result, source.plannedFiles(), listener, negotiation);
            return;
        }
        if (!source.zip()) {
            var plannedFile = source.plannedFiles().getFirst();
            if (!negotiation.isUnreadable(plannedFile)) {
                importPlannedFile(
                        result,
                        parsed,
                        plannedFile,
                        source.file(),
                        reservedSchemaNames,
                        listener,
                        negotiation);
            }
            return;
        }

        // The plan was built with the same predicate over the same archive, so streaming it again
        // yields the importable entries in exactly the order they were planned in.
        var unreached =
                forEachZipEntry(
                        source,
                        "Unable to import the remaining graphs of zip file '{}': {}",
                        (plannedFile, content) -> {
                            if (negotiation.isUnreadable(plannedFile)) {
                                return;
                            }
                            if (listener.isCancelled()) {
                                listener.finished(plannedFile.index(), Outcome.SKIPPED, null);
                                return;
                            }
                            importPlannedFile(
                                    result,
                                    parsed,
                                    plannedFile,
                                    InMemoryMultipartFile.of(plannedFile.fileName(), content),
                                    reservedSchemaNames,
                                    listener,
                                    negotiation);
                        });
        failRemaining(result, unreached, listener, negotiation);
    }

    /**
     * Reads one planned file as a schema, as a constraints file or, if it holds both, as each of
     * them in full. Storing the graph is what merges its prefixes into those of the dataset, so the
     * decisions taken on them have to be applied to it first.
     */
    private void importPlannedFile(
            ImportResult result,
            List<ParsedFile> parsed,
            PlannedFile plannedFile,
            MultipartFile file,
            Set<String> reservedSchemaNames,
            GraphImportListener listener,
            PrefixNegotiation negotiation) {
        if (listener.isCancelled()) {
            listener.finished(plannedFile.index(), Outcome.SKIPPED, null);
            return;
        }
        listener.started(plannedFile.index());
        try {
            var content = negotiation.contentOf(plannedFile);
            var constraints = content.hasConstraints() ? parseConstraints(file) : null;
            var schema =
                    content.hasSchema()
                            ? parseSchema(
                                    plannedFile, file, reservedSchemaNames, negotiation.resolved())
                            : null;
            // Reported as imported only once it is actually in the workspace, which happens after
            // everything has been read.
            parsed.add(
                    new ParsedFile(
                            plannedFile.index(), plannedFile.fileName(), schema, constraints));
        } catch (ResponseStatusException exception) {
            logger.warn("Unable to import '{}': {}", plannedFile.fileName(), exception.getReason());
            result.failedFileNames().add(plannedFile.fileName());
            listener.failed(plannedFile.index(), exception.getReason());
        } catch (RuntimeException exception) {
            logger.warn(
                    "Unable to import '{}': {}", plannedFile.fileName(), exception.getMessage());
            result.failedFileNames().add(plannedFile.fileName());
            listener.finished(plannedFile.index(), Outcome.FAILED, null);
        }
    }

    private ParsedGraph parseSchema(
            PlannedFile plannedFile,
            MultipartFile file,
            Set<String> reservedSchemaNames,
            ResolvedPrefixes resolved) {
        requireUtf8(file);
        var schemaName =
                ImportedSchemaNames.ensureUnique(
                        ImportedSchemaNames.normalize(
                                plannedFile.requestedSchemaName(), plannedFile.fileName()),
                        reservedSchemaNames);
        var graph = parseGraph(file, schemaName);
        resolved.applyTo(graph.getPrefixMapping());
        // Storing the graphs rejects invalid comments too, but fails every file of the upload.
        CIMModifyingUtils.removeCommentLanguageTags(graph);
        return new ParsedGraph(schemaName, graph, findUndisplayableProperties(graph));
    }

    private static ConstraintsFile.ParsedText parseConstraints(MultipartFile file) {
        return ConstraintsFile.ParsedText.of(
                ConstraintsFileService.turtleOf(
                        bytesOf(file), PrefixScanner.languageOf(file.getOriginalFilename())));
    }

    /** Refuses Turtle and N-Triples whose malformed bytes Jena would replace without an error. */
    private static void requireUtf8(MultipartFile file) {
        var lang = PrefixScanner.languageOf(file.getOriginalFilename());
        var alwaysUtf8 = lang.equals(Lang.TURTLE) || lang.equals(Lang.NTRIPLES);
        if (alwaysUtf8 && ConstraintsFile.decodeUtf8(bytesOf(file)) == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    lang.equals(Lang.TURTLE)
                            ? "A Turtle file has to be UTF-8."
                            : "An N-Triples file has to be UTF-8.");
        }
    }

    private static byte[] bytesOf(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Reports the files nothing else will, or the import waits on them forever. */
    private void failRemaining(
            ImportResult result,
            List<PlannedFile> plannedFiles,
            GraphImportListener listener,
            PrefixNegotiation negotiation) {
        for (var plannedFile : plannedFiles) {
            if (negotiation.isUnreadable(plannedFile)) {
                continue;
            }
            result.failedFileNames().add(plannedFile.fileName());
            listener.finished(plannedFile.index(), Outcome.FAILED, null);
        }
    }

    /**
     * Hangs every graph and constraints file of this upload into the workspace at once.
     *
     * <p>Two things follow from doing it here rather than per file. The write lock is taken only
     * after everything is parsed, so the workspace stays readable while a large upload is being
     * read; and one upload becomes one entry in the history, because the user performed one import,
     * not one per file they happened to select.
     *
     * <p>The decided prefixes are rewritten here too: they only make sense next to the graphs that
     * contested them, so an upload that stores nothing must not leave them renamed.
     */
    private void swapIn(
            ImportResult result,
            String workspaceName,
            List<ParsedFile> parsed,
            ResolvedPrefixes resolved,
            GraphImportListener listener) {
        if (parsed.isEmpty()) {
            return;
        }
        // The import may name a workspace that does not exist yet, and one it works in must not be
        // left read-only. Created at the first write, not up front: an import that writes nothing
        // leaves nothing behind, and a new workspace's prefixes cannot contest the first file's.
        databasePort.createWorkspaceIfAbsent(workspaceName);
        var constraintsFiles = new HashMap<Integer, ConstraintsFile>();
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            resolved.rewriteWorkspacePrefixes(transaction.prefixes())
                    .ifPresent(transaction::setPrefixes);
            for (var file : parsed) {
                if (file.schema() != null) {
                    transaction.deleteGraph(file.schema().uri());
                    transaction.createGraph(file.schema().uri(), file.schema().graph());
                }
                if (file.constraints() != null) {
                    constraintsFiles.put(file.index(), storeConstraints(transaction, file));
                }
            }
            transaction.commit(importMessage(parsed, constraintsFiles));
        } catch (RuntimeException exception) {
            logger.warn("Unable to store the imported graphs: {}", exception.getMessage());
            for (var file : parsed) {
                result.failedFileNames().add(file.fileName());
                listener.finished(file.index(), Outcome.FAILED, null);
            }
            return;
        }
        for (var file : parsed) {
            var constraintsFile = constraintsFiles.get(file.index());
            if (constraintsFile != null) {
                result.importedConstraintsFileNames().add(constraintsFile.getName());
                addWarning(result, file, constraintsFile.getName(), parseErrorOf(constraintsFile));
                listener.storedAsConstraintsFile(file.index(), constraintsFile.getName());
            }
            var schema = file.schema();
            if (schema != null) {
                result.importedSchemaNames().add(schema.uri());
                addWarning(result, file, schema.uri(), schema.undisplayableProperties());
            }
            listener.finished(file.index(), Outcome.IMPORTED, schema == null ? null : schema.uri());
        }
    }

    /** Stores the constraints of a file under its name, numbered if the workspace has that name. */
    private static ConstraintsFile storeConstraints(
            WorkspaceTransaction transaction, ParsedFile file) {
        var files = transaction.constraintsFiles();
        var takenNames =
                files.values().stream().map(ConstraintsFile::getName).collect(Collectors.toSet());
        var name =
                SchemaNames.uniqueFileName(
                        ImportedSchemaNames.normalize(null, file.fileName()),
                        "",
                        ".ttl",
                        takenNames);
        var stored = new ConstraintsFile(UUID.randomUUID(), name, file.constraints());
        files.put(stored.getId(), stored);
        return stored;
    }

    private static void addWarning(
            ImportResult result, ParsedFile file, String storedName, List<UncarriedItem> items) {
        if (!items.isEmpty()) {
            result.warnings().add(new ImportWarning(file.fileName(), storedName, items));
        }
    }

    private static List<UncarriedItem> parseErrorOf(ConstraintsFile file) {
        var error = file.getParseError();
        if (error == null) {
            return List.of();
        }
        var place = error.line() < 0 ? file.getName() : "Line " + error.line();
        return List.of(
                new UncarriedItem(
                        place,
                        "stored as a constraints file, but not valid Turtle: " + error.message()));
    }

    private static String importMessage(
            List<ParsedFile> parsed, Map<Integer, ConstraintsFile> constraintsFiles) {
        var schemas = parsed.stream().map(ParsedFile::schema).filter(Objects::nonNull).toList();
        if (constraintsFiles.isEmpty()) {
            return schemas.size() == 1
                    ? ChangeDescriptions.actionOn("Imported", "schema", schemas.getFirst().uri())
                    : "Imported " + count(schemas.size(), "schema");
        }
        var files = count(constraintsFiles.size(), "constraints file");
        return schemas.isEmpty()
                ? "Imported " + files
                : "Imported " + count(schemas.size(), "schema") + " and " + files;
    }

    private static String count(int number, String noun) {
        return number + " " + noun + (number == 1 ? "" : "s");
    }

    /**
     * A file that has been read but not yet stored in the workspace.
     *
     * @param schema the schema of the file, {@code null} if it holds constraints only
     * @param constraints the constraints of the file, {@code null} if it holds none
     */
    private record ParsedFile(
            int index,
            String fileName,
            ParsedGraph schema,
            ConstraintsFile.ParsedText constraints) {}

    /** A graph that has been read but not yet hung into the workspace. */
    private record ParsedGraph(
            String uri, Graph graph, List<UncarriedItem> undisplayableProperties) {}

    /** Why such a property stays invisible, which the warning carries as its reason. */
    private static final String NOT_DISPLAYABLE =
            "stored, but carries no CIM stereotype or association use";

    private static final String NO_DERIVED_DOMAIN =
            "stored, but not shown: schema:domainIncludes names no class of the schema, or the"
                    + " property has no cims:dataType or rdfs:range";

    private static final String SHOWN_IN_ONE_CLASS =
            "schema:domainIncludes names several classes, shown only in <%s>";

    /**
     * Finds properties that are imported but will not be displayed in the editor. RDFArchitect only
     * renders an {@code rdf:Property} that has a domain as an attribute (when it carries the {@code
     * UML#attribute} stereotype) or as an association (when it carries {@code
     * cims:AssociationUsed}). A domain-bound property with neither marker is stored but stays
     * invisible, so we surface it as a warning instead of dropping it silently. Properties with
     * {@code schema:domainIncludes} that are shown in no class or in only one of several are
     * reported as well.
     *
     * @param graph the parsed graph to inspect
     * @return one item per such property, each saying which it is and why it is reported
     */
    private List<UncarriedItem> findUndisplayableProperties(Graph graph) {
        var model = ModelFactory.createModelForGraph(graph);
        var undisplayableProperties = new ArrayList<UncarriedItem>();
        model.listSubjectsWithProperty(RDF.type, RDF.Property)
                .filterKeep(Resource::isURIResource)
                .filterKeep(property -> property.hasProperty(RDFS.domain))
                .filterDrop(ImportGraphsService::isDisplayable)
                .forEachRemaining(
                        property ->
                                undisplayableProperties.add(
                                        new UncarriedItem(
                                                propertyName(property), NOT_DISPLAYABLE)));
        for (var property : DerivedDomainUtils.listPropertiesWithDomainIncludes(model)) {
            domainIncludesWarning(property)
                    .map(reason -> new UncarriedItem(propertyName(property), reason))
                    .ifPresent(undisplayableProperties::add);
        }
        return undisplayableProperties;
    }

    private static boolean isDisplayable(Resource property) {
        return property.hasProperty(CIMS.stereotype, CIMStereotypes.attribute)
                || property.hasProperty(CIMS.associationUsed);
    }

    private Optional<String> domainIncludesWarning(Resource property) {
        if (!property.hasProperty(RDFS.domain)) {
            return Optional.of(NO_DERIVED_DOMAIN);
        }
        if (isDisplayable(property)
                && DerivedDomainUtils.hasDerivedDomain(property)
                && DerivedDomainUtils.listIncludedClasses(property).size() > 1) {
            return Optional.of(
                    SHOWN_IN_ONE_CLASS.formatted(
                            property.getPropertyResourceValue(RDFS.domain).getURI()));
        }
        return Optional.empty();
    }

    private String propertyName(Resource property) {
        var label = property.getProperty(RDFS.label);
        if (label != null && label.getObject().isLiteral()) {
            return label.getString();
        }
        var localName = property.getLocalName();
        return localName == null || localName.isBlank() ? property.getURI() : localName;
    }

    private Set<String> loadExistingSchemaNames(String workspaceName) {
        try {
            return new HashSet<>(databasePort.listSchemaNames(workspaceName));
        } catch (RuntimeException _) {
            return new HashSet<>();
        }
    }

    private Graph parseGraph(MultipartFile file, String schemaName) {
        return new GraphFileSourceBuilderImpl()
                .setFile(file)
                .setGraphName(schemaName)
                .build()
                .graph();
    }

    private boolean isZipFile(MultipartFile file) {
        var originalFilename = Optional.ofNullable(file.getOriginalFilename()).orElse("");
        return originalFilename.toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    private boolean isGraphFile(String fileName) {
        return fileName != null && RDFFileLanguages.of(fileName) != null;
    }

    /**
     * One uploaded file together with the graph files it contributes to the import.
     *
     * @param unreadableReason why the archive could not be opened, or {@code null} when it could
     */
    private record PlannedSource(
            MultipartFile file,
            boolean zip,
            List<PlannedFile> plannedFiles,
            String unreadableReason) {}

    /** One graph file of the import, in the order the import will process it. */
    private record PlannedFile(
            int index, String fileName, String requestedSchemaName, long sizeBytes) {

        PlannedImport toPlannedImport() {
            return new PlannedImport(index, fileName, sizeBytes);
        }
    }

    private record ScanResult(PlannedFile plannedFile, ScannedFile scanned) {}

    /**
     * What the prefix scan settled: what to do with the prefixes, which files already failed, and
     * what the files hold.
     */
    private record PrefixNegotiation(
            ResolvedPrefixes resolved,
            Set<Integer> unreadableIndices,
            Map<Integer, Content> contents) {

        private static PrefixNegotiation none() {
            return new PrefixNegotiation(ResolvedPrefixes.none(), Set.of(), Map.of());
        }

        private Content contentOf(PlannedFile plannedFile) {
            return contents.get(plannedFile.index());
        }

        private boolean isUnreadable(PlannedFile plannedFile) {
            return unreadableIndices.contains(plannedFile.index());
        }
    }
}
