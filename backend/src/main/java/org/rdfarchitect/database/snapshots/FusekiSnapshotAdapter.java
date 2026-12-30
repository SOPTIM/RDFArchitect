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

package org.rdfarchitect.database.snapshots;

import static org.rdfarchitect.database.snapshots.SnapshotUtils.constructSnapshotName;
import static org.rdfarchitect.database.snapshots.SnapshotUtils.findSnapshotName;
import static org.rdfarchitect.database.snapshots.SnapshotUtils.generateBase64Token;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.system.Txn;
import org.rdfarchitect.config.DatabaseConfig;
import org.rdfarchitect.database.ConstraintsFilesGraph;
import org.rdfarchitect.database.DatabaseConnection;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.SchemaIri;
import org.rdfarchitect.database.SnapshotPort;
import org.rdfarchitect.database.implementations.http.FusekiHttpAdminProtocol;
import org.rdfarchitect.exception.database.DataAccessException;
import org.rdfarchitect.exception.database.FusekiServerException;
import org.rdfarchitect.exception.database.SnapshotException;
import org.rdfarchitect.rdf.graph.GraphUtils;

import java.util.LinkedHashMap;
import java.util.Map;

public class FusekiSnapshotAdapter implements SnapshotPort {

    private final DatabasePort databasePort;
    private final DatabaseConnection databaseConnection;
    private final FusekiHttpAdminProtocol fusekiHttpAdminProtocol;
    private final String fusekiEndpoint;

    public FusekiSnapshotAdapter(
            DatabasePort databasePort,
            DatabaseConnection databaseConnection,
            DatabaseConfig databaseConfig) {
        this.databasePort = databasePort;
        this.databaseConnection = databaseConnection;
        this.fusekiEndpoint = databaseConfig.getHttpEndpoint();
        this.fusekiHttpAdminProtocol = new FusekiHttpAdminProtocol(fusekiEndpoint);
    }

    @Override
    public String createSnapshot(String workspaceName) {
        if (!fusekiHttpAdminProtocol.ping()) {
            throw new FusekiServerException("Server not available");
        }
        if (!databasePort.listDatasets().contains(workspaceName)) {
            throw new DataAccessException("Dataset '" + workspaceName + "' does not exist");
        }

        var base64Token = generateBase64Token();
        String snapshotName = constructSnapshotName(workspaceName, base64Token);
        String fusekiSnapshotURL = fusekiEndpoint + "/" + snapshotName;
        var modelsByGraphIri = readWorkspace(workspaceName);

        fusekiHttpAdminProtocol.createDataset(snapshotName);

        try (RDFConnection conn = RDFConnection.connect(fusekiSnapshotURL)) {
            Txn.executeWrite(conn, () -> modelsByGraphIri.forEach(conn::put));
        } catch (Exception e) {
            fusekiHttpAdminProtocol.deleteDataset(snapshotName);
            throw new DataAccessException("Error creating dataset snapshot", e);
        }
        return base64Token;
    }

    /**
     * Reads the schemas, their prefixes and the constraints files in one transaction, so that the
     * snapshot shows one state of the workspace.
     */
    private Map<String, Model> readWorkspace(String workspaceName) {
        var modelsByGraphIri = new LinkedHashMap<String, Model>();
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            for (var schemaName : transaction.schemaNames()) {
                var copiedGraph = GraphUtils.deepCopy(transaction.graph(schemaName).getRdfGraph());
                copiedGraph.getPrefixMapping().setNsPrefixes(transaction.prefixes());
                GraphUtils.removeUUIDs(copiedGraph);
                modelsByGraphIri.put(
                        SchemaIri.of(schemaName), ModelFactory.createModelForGraph(copiedGraph));
            }
            var files = transaction.constraintsFiles().values();
            if (!files.isEmpty()) {
                modelsByGraphIri.put(
                        ConstraintsFilesGraph.IRI,
                        ConstraintsFilesGraph.write(files).setNsPrefixes(transaction.prefixes()));
            }
        }
        return modelsByGraphIri;
    }

    @Override
    public void fetchSnapshot(String base64Token) {
        if (!fusekiHttpAdminProtocol.ping()) {
            throw new FusekiServerException("Server not available");
        }
        if (!snapshotExists(base64Token)) {
            throw new SnapshotException("Snapshot with token " + base64Token + " does not exist");
        }
        databasePort.fetchSnapshot(databaseConnection, base64Token);
    }

    @Override
    public boolean snapshotExists(String base64Token) {
        return findSnapshotName(databaseConnection.listDatasets(), base64Token) != null;
    }

    @Override
    public boolean isAvailable() {
        return fusekiHttpAdminProtocol.ping();
    }
}
