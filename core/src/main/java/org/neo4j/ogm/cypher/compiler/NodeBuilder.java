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
package org.neo4j.ogm.cypher.compiler;

import java.util.Collection;
import java.util.Set;

import org.neo4j.ogm.model.Node;

/**
 * Builds a node to be persisted in the database.
 *
 * @author Luanne Misquitta
 * @author Mark Angrish
 * @author Michael J. Simons
 */
public interface NodeBuilder extends PropertyContainerBuilder<NodeBuilder> {

    Long reference();

    NodeBuilder addLabels(Collection<String> labels);

    Node node();

    /**
     * @param typeLabel The label identifying the concrete type of the entity represented by this node
     * @return This builder
     */
    NodeBuilder setTypeLabel(String typeLabel);

    NodeBuilder setPrimaryIndex(String primaryIndexField);

    NodeBuilder setPreviousDynamicLabels(Set<String> previousDynamicLabels);
}
