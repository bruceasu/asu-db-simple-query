package me.asu.db;

import java.sql.*;

public class JdbcExecutor implements DbExecutor {

    private final String url;
    private final String user;
    private final String pass;

    public JdbcExecutor(String url, String user, String pass) {
        this.url = url;
        this.user = user;
        this.pass = pass;
    }

    @Override
    public void executeSql(String sql) throws Exception {
        try (Connection conn = DriverManager.getConnection(url, user, pass);
             Statement st = conn.createStatement()) {

            boolean hasResult = st.execute(sql);

            if (hasResult) {
                try (ResultSet rs = st.getResultSet()) {
                    print(rs);
                }
            } else {
                System.out.println("Update count: " + st.getUpdateCount());
            }
        }
    }

    private void print(ResultSet rs) throws Exception {
        ResultSetMetaData md = rs.getMetaData();
        int cols = md.getColumnCount();

        while (rs.next()) {
            for (int i = 1; i <= cols; i++) {
                System.out.print(rs.getString(i) + "\t");
            }
            System.out.println();
        }
    }
}