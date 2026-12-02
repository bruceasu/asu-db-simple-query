package me.asu.db;

@SuppressWarnings("unused")
public interface DbExecutor {
    void executeSql(String sql) throws Exception;
}