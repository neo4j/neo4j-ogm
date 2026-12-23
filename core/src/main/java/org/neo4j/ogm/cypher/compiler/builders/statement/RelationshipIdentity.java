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

import java.util.HashMap;
import java.util.Map;

import org.neo4j.ogm.model.Edge;

/**
 * Neo4j reuses the ids of deleted relationships, so the id alone does not guarantee that a relationship is still the same.
 * As neither the type nor the nodes of a relationship can change, those are checked as well. The direction is ignored, as
 * undirected relationships might have been traversed from either side.
 */
final class RelationshipIdentity {

    // The nodes are not part of the pattern on purpose, so that the lookup always starts with the id of the relationship.
    static final String MATCH = "MATCH ()-[r]->() WHERE ID(r) = row.relId AND type(r) = row.relType "
        + "AND [ID(startNode(r)), ID(endNode(r))] IN [[row.startNodeId, row.endNodeId], [row.endNodeId, row.startNodeId]] ";

    static Map<String, Object> toRow(Edge edge) {
        Map<String, Object> row = new HashMap<>();
        row.put("relId", edge.getId());
        row.put("relType", edge.getType());
        row.put("startNodeId", edge.getStartNode());
        row.put("endNodeId", edge.getEndNode());
        return row;
    }

    private RelationshipIdentity() {
    }
}
