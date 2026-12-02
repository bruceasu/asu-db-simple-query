package me.asu.db;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.MongoDatabase;
import org.bson.Document;

public class MongoExecutor implements AutoCloseable {

    private final MongoClient client;

    public MongoExecutor(String uri) {
        this.client = MongoClients.create(uri);
    }

    public void eval(String dbName, String collection, String jsonQuery) {
        MongoDatabase db = client.getDatabase(dbName);
        MongoCollection<Document> col = db.getCollection(collection);

        Document query = Document.parse(jsonQuery);

        try (MongoCursor<Document> cursor = col.find(query).iterator()) {
            while (cursor.hasNext()) {
                System.out.println(cursor.next().toJson());
            }
        }
    }

    @Override
    public void close() {
        client.close();
    }
}
