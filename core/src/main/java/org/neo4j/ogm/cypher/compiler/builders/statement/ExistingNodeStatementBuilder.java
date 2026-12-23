/*
 * Copyright (c) 2002-2026 "Neo4j,"
 * Neo4j Sweden AB [http://neo4j.com]
 *
 * This file is part of Neo4j.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.neo4j.ogm.cypher.compiler.builders.statement;

import static java.util.stream.Collectors.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.neo4j.ogm.cypher.compiler.CypherStatementBuilder;
import org.neo4j.ogm.internal.SchemaNames;
import org.neo4j.ogm.model.Node;
import org.neo4j.ogm.request.OptimisticLockingConfig;
import org.neo4j.ogm.request.Statement;
import org.neo4j.ogm.request.StatementFactory;

/**
 * @author Luanne Misquitta
 * @author Mark Angrish
 * @author Michael J. Simons
 */
public class ExistingNodeStatementBuilder implements CypherStatementBuilder {

    private final StatementFactory statementFactory;

    private final Set<Node> existingNodes;

    public ExistingNodeStatementBuilder(Set<Node> existingNodes, StatementFactory statementFactory) {
        this.existingNodes = existingNodes;
        this.statementFactory = statementFactory;
    }

    @Override
    public Statement build() {

        final Map<String, Object> parameters = new HashMap<>();
        final StringBuilder queryBuilder = new StringBuilder();

        if (existingNodes != null && !existingNodes.isEmpty()) {
            Node firstNode = existingNodes.iterator().next();

            queryBuilder
                .append("UNWIND $rows as row MATCH (n) WHERE ID(n)=row.nodeId ")
                // Neo4j reuses the ids of deleted nodes, so the id alone does not guarantee that this is still the same node.
                // Not all labels of the entity are required, as nodes might have been loaded via a super type's label only.
                .append("AND (row.nodeLabel IN labels(n) OR all(label IN labels(n) WHERE label IN $labels)) ");

            if (firstNode.hasVersionProperty()) {
                queryBuilder.append(OptimisticLockingUtils.getFragmentForExistingNodesAndRelationships(firstNode, "n"));
            }

            Set<String> previousDynamicLabels = firstNode.getPreviousDynamicLabels();
            for (String label : previousDynamicLabels) {
                queryBuilder.append("REMOVE n:").append(SchemaNames.sanitize(label, true).orElseThrow()).append(" ");
            }

            queryBuilder.append(firstNode.createPropertyRemovalFragment("n"));

            queryBuilder.append("SET n");
            for (String label : firstNode.getLabels()) {
                queryBuilder.append(":").append(SchemaNames.sanitize(label, true).orElseThrow());
            }

            queryBuilder.append(" SET n += row.props RETURN row.nodeId as ref, ID(n) as id, $type as type");
            List<Map<?, ?>> rows = existingNodes.stream().map(ExistingNodeStatementBuilder::toRow).collect(toList());
            Set<String> knownLabels = new LinkedHashSet<>(Arrays.asList(firstNode.getLabels()));
            knownLabels.addAll(previousDynamicLabels);
            parameters.put("type", "node");
            parameters.put("labels", new ArrayList<>(knownLabels));
            parameters.put("rows", rows);

            if (firstNode.hasVersionProperty()) {
                OptimisticLockingConfig olConfig = new OptimisticLockingConfig(rows.size(),
                    firstNode.getLabels(), firstNode.getVersion().getKey(), firstNode.getPrimaryIndex());
                return statementFactory.statement(queryBuilder.toString(), parameters, olConfig);
            }
        }

        return statementFactory.statement(queryBuilder.toString(), parameters);
    }

    private static Map<String, Object> toRow(Node node) {
        Map<String, Object> row = node.toRow("nodeId");
        row.put("nodeLabel", node.getTypeLabel());
        return row;
    }
}
