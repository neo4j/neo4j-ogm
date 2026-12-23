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
package org.neo4j.ogm.exception;

import java.io.Serial;

/**
 * Thrown when an entity with a native id should be saved, but the node or relationship it represents does not exist anymore.
 * Neo4j reuses the ids of deleted nodes and relationships, so the id might be in use by something else in the meantime.
 *
 * @since 5.2.1
 */
public final class StaleEntityException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1355202612230001L;

    /**
     * Create exception with given message
     *
     * @param message message
     */
    public StaleEntityException(String message) {
        super(message);
    }
}
