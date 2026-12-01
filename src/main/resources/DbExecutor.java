package me.asu.db;

public interface DbExecutor {
    void executeSql(String sql) throws Exception;
}