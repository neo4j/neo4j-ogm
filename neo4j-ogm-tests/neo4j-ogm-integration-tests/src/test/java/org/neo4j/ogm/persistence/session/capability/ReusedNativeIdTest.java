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
package org.neo4j.ogm.persistence.session.capability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.neo4j.ogm.domain.gh1355.Book;
import org.neo4j.ogm.domain.gh1355.Document;
import org.neo4j.ogm.domain.gh1355.Product;
import org.neo4j.ogm.domain.gh1355.Reference;
import org.neo4j.ogm.exception.StaleEntityException;
import org.neo4j.ogm.session.Neo4jSession;
import org.neo4j.ogm.session.Session;
import org.neo4j.ogm.session.SessionFactory;
import org.neo4j.ogm.testutil.TestContainersTestBase;

/**
 * Neo4j hands out the native ids of deleted nodes again. Entities that are still referenced from the Java object graph
 * after their node has been deleted must not be written onto the unrelated node that got their former id.
 */
class ReusedNativeIdTest extends TestContainersTestBase { // GH-1355

    private static SessionFactory sessionFactory;

    private Session session;

    @BeforeAll
    static void openSessionFactory() {
        sessionFactory = new SessionFactory(getDriver(), "org.neo4j.ogm.domain.gh1355");
    }

    @AfterAll
    static void closeSessionFactory() {
        sessionFactory.close();
    }

    @BeforeEach
    void openSession() {
        session = sessionFactory.openSession();
        session.purgeDatabase();
    }

    /**
     * The scenario from the issue, relying on the database to actually reuse ids.
     */
    @Test
    void shouldFailInsteadOfMixingLabels() {

        List<Document> documents = createDocuments();
        Book book = new Book("A book");
        book.setArchives(new HashSet<>(documents));
        session.save(book);
        session.query("MATCH (n:Document) WITH n LIMIT 300 DETACH DELETE n", Map.of());
        waitUntilIdsAreReused(documents);

        List<Product> products = new ArrayList<>();
        for (int i = 0; i < 1000; ++i) {
            products.add(new Product("product" + i));
        }
        session.save(products);

        book.setProducts(new HashSet<>(products));
        assertThatExceptionOfType(StaleEntityException.class).isThrownBy(() -> session.save(book))
            .withMessageContaining("Document with id");
        assertNoMixedNodes();

        // Refreshing the object graph solves the issue
        session.clear();
        Book reloadedBook = session.load(Book.class, book.getId());
        assertThat(reloadedBook.getArchives()).hasSize(700);
        reloadedBook.setProducts(new HashSet<>(products));
        session.save(reloadedBook);

        assertNoMixedNodes();
        assertThat(sessionFactory.openSession().loadAll(Book.class)).singleElement()
            .satisfies(b -> assertThat(b.getProducts()).hasSize(1000));
    }

    /**
     * New nodes could get the id of a stale entity that is part of the very same save operation.
     */
    @Test
    void shouldFailWhenIdCouldBeReusedDuringSave() {

        List<Document> documents = createDocuments();
        session.query("MATCH (n:Document) DETACH DELETE n", Map.of());
        waitUntilIdsAreReused(documents);

        Book book = new Book("A book");
        book.setArchives(new HashSet<>(documents));
        for (int i = 0; i < 1000; ++i) {
            book.getProducts().add(new Product("product" + i));
        }

        assertStale(book);
        assertThat(count("MATCH (n) WHERE n:Product OR n:Book RETURN count(n) AS cnt")).isZero();
    }

    @Test
    void shouldNotWriteStaleEntityOntoUnrelatedNode() {

        Product product = new Product("product");
        session.save(product);

        Book book = new Book("A book");
        book.getArchives().add(staleDocument(product.getId()));

        assertStale(book);
        assertThat(sessionFactory.openSession().load(Product.class, product.getId()).getName()).isEqualTo("product");
    }

    /**
     * Both the stale entity and the entity now owning the id are reachable from the same root.
     */
    @Test
    void shouldDetectStaleEntityNextToActualOwnerOfId() {

        Product product = new Product("product");
        session.save(product);

        Book book = new Book("A book");
        book.getArchives().add(staleDocument(product.getId()));
        book.getProducts().add(product);

        assertStale(book);
        // The product is known and not dirty in this session
        assertThatExceptionOfType(StaleEntityException.class).isThrownBy(() -> session.save(book));
        assertNoMixedNodes();
    }

    @Test
    void shouldFailOnNewRelationshipToDeletedNode() {

        Product product = new Product("product");
        session.save(product);
        execute("MATCH (n:Product) DETACH DELETE n");

        Book book = new Book("A book");
        book.getProducts().add(product); // Not dirty, hence no attempt to update it

        assertThatExceptionOfType(StaleEntityException.class).isThrownBy(() -> session.save(book))
            .withMessageContaining("Could not create the following relationships");
        assertThat(count("MATCH (n:Book) RETURN count(n) AS cnt")).isZero();
    }

    @Test
    void shouldUpdateExistingRelationshipEntityAfterClear() {

        Reference reference = createReference();
        session.clear();
        reference.setNote("changed");
        session.save(reference);

        assertThat(count("MATCH (:Book)-[r:REFERENCES {note: 'changed'}]->(:Product) RETURN count(r) AS cnt")).isOne();
    }

    @Test
    void shouldFailOnDeletedRelationshipEntity() {

        Reference reference = createReference();
        session.query("MATCH ()-[r:REFERENCES]->() DELETE r", Map.of());

        assertStale(reference);
    }

    /**
     * The relationship owning the id differs either in type, or only in its nodes.
     */
    @ParameterizedTest
    @ValueSource(strings = { "SOMETHING_ELSE", "REFERENCES" })
    void shouldNotWriteStaleRelationshipEntityOntoUnrelatedRelationship(String type) {

        Reference reference = createReference();
        session.query("MATCH ()-[r:REFERENCES]->() DELETE r", Map.of());
        reference.setId(execute(
            "CREATE (:Book {name: 'other'})-[r:" + type + " {note: 'other'}]->(:Product {name: 'other'}) RETURN id(r)"));

        assertStale(reference);
        assertThat(count("MATCH ()-[r {note: 'other'}]->() RETURN count(r) AS cnt")).isOne();
    }

    @Test
    void shouldDetectDifferentRelationshipEntitiesSharingAnId() {

        Reference reference = createReference();
        Book book = new Book("Another book");
        Reference stale = new Reference(book, reference.getProduct(), "stale");
        stale.setId(reference.getId());
        book.getReferences().add(stale);
        book.getReferences().add(new Reference(book, reference.getProduct(), "new"));

        assertThatExceptionOfType(StaleEntityException.class)
            .isThrownBy(() -> sessionFactory.openSession().save(List.of(reference, book)))
            .withMessageContaining("share the id");
    }

    /**
     * The session still knows the deleted relationship and tries to delete it by its id.
     */
    @Test
    void shouldNotDeleteUnrelatedRelationship() {

        Reference reference = createReference();
        Session otherSession = sessionFactory.openSession();
        Book book = otherSession.load(Book.class, execute("MATCH (b:Book) RETURN id(b)"));
        execute("MATCH ()-[r:REFERENCES]->() DELETE r");

        // Hand out new relationships until the id is in use again
        Long id = reference.getId();
        boolean reused = false;
        for (int i = 0; i < 100 && !reused; ++i) {
            for (Long newId : sessionFactory.openSession().query(Long.class,
                "UNWIND range(1, 500) AS i CREATE (:Probe)-[r:PROBE]->(:Probe) RETURN id(r)", Map.of())) {
                reused = reused || id.equals(newId);
            }
        }
        assumeThat(reused).as("database reuses ids of relationships").isTrue();

        long before = count("MATCH ()-[r:PROBE]->() RETURN count(r) AS cnt");
        book.getReferences().clear();
        otherSession.save(book);
        assertThat(count("MATCH ()-[r:PROBE]->() RETURN count(r) AS cnt")).isEqualTo(before);
    }

    @Test
    void shouldNotDeleteUnrelatedNode() {

        Product product = new Product("product");
        session.save(product);

        session.delete(staleDocument(product.getId()));

        assertThat(count("MATCH (n:Product) RETURN count(n) AS cnt")).isOne();
        // The session must still know the actual owner of the id
        assertThat(((Neo4jSession) session).context().getNodeEntity(product.getId())).isSameAs(product);

        session.clear();
        session.delete(product);
        assertThat(count("MATCH (n:Product) RETURN count(n) AS cnt")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = { "SOMETHING_ELSE", "REFERENCES" })
    void shouldNotDeleteUnrelatedRelationshipViaStaleEntity(String type) {

        Reference reference = createReference();
        session.query("MATCH ()-[r:REFERENCES]->() DELETE r", Map.of());
        reference.setId(execute(
            "CREATE (:Book {name: 'other'})-[r:" + type + " {note: 'other'}]->(:Product {name: 'other'}) RETURN id(r)"));

        session.delete(reference);

        assertThat(count("MATCH ()-[r {note: 'other'}]->() RETURN count(r) AS cnt")).isOne();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void shouldDeleteRelationshipEntity(boolean clearSession) {

        Reference reference = createReference();
        if (clearSession) {
            session.clear();
        } else {
            // The nodes known to the session are relevant, not the changed ones
            reference.setProduct(new Product("another product"));
        }

        session.delete(reference);

        assertThat(count("MATCH ()-[r:REFERENCES]->() RETURN count(r) AS cnt")).isZero();
        assertThat(count("MATCH (n:Product) RETURN count(n) AS cnt")).isOne();
    }

    /**
     * Nodes without the label of the concrete type can be mapped as long as the type can be determined via a super type.
     */
    @Test
    void shouldSaveAndDeleteNodesHavingOnlyLabelsOfSuperTypes() {

        Document document = new Document("changed");
        document.setId(execute("CREATE (n:Archive:BaseEntity) RETURN id(n)"));

        session.save(document);
        assertThat(count("MATCH (n:Document {name: 'changed'}) RETURN count(n) AS cnt")).isOne();

        document.setId(execute("CREATE (n:Archive:BaseEntity {name: 'to be deleted'}) RETURN id(n)"));
        sessionFactory.openSession().delete(document);
        assertThat(count("MATCH (n {name: 'to be deleted'}) RETURN count(n) AS cnt")).isZero();
    }

    private List<Document> createDocuments() {
        List<Document> documents = new ArrayList<>();
        for (int i = 0; i < 1000; ++i) {
            documents.add(new Document("doc" + i));
        }
        session.save(documents);
        return documents;
    }

    private static Document staleDocument(Long id) {
        Document document = new Document("product"); // Same name as the product, so that the hashes are the same, too
        document.setId(id);
        return document;
    }

    private Reference createReference() {
        Book book = new Book("A book");
        Reference reference = new Reference(book, new Product("product"), "note");
        book.getReferences().add(reference);
        session.save(book);
        return reference;
    }

    private static void assertStale(Object entity) {
        assertThatExceptionOfType(StaleEntityException.class)
            .isThrownBy(() -> sessionFactory.openSession().save(entity));
        assertNoMixedNodes();
    }

    private static Long execute(String query) {
        return sessionFactory.openSession().queryForObject(Long.class, query, Map.of());
    }

    /**
     * The database doesn't make the ids available immediately after deletion.
     */
    private static void waitUntilIdsAreReused(List<Document> deletedDocuments) {

        Set<Long> deletedIds = deletedDocuments.stream().map(Document::getId).collect(Collectors.toSet());
        boolean reused = false;
        for (int i = 0; i < 100 && !reused; ++i) {
            // Don't delete the probes, otherwise their ids would be unavailable for some time, too.
            for (Long id : sessionFactory.openSession()
                .query(Long.class, "UNWIND range(1, 500) AS i CREATE (n:Probe) RETURN id(n)", Map.of())) {
                reused = reused || deletedIds.contains(id);
            }
        }
        assumeThat(reused).as("database reuses ids").isTrue();
    }

    private static void assertNoMixedNodes() {
        assertThat(count("MATCH (n) WHERE n:Product AND n:Archive RETURN count(n) AS cnt"))
            .as("number of nodes having labels from different branches of the hierarchy")
            .isZero();
    }

    private static long count(String query) {
        return sessionFactory.openSession().queryForObject(Long.class, query, Map.of());
    }
}
