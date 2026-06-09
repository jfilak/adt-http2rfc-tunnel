package io.github.jfilak.adt.http2rfc;

import com.sap.conn.jco.ext.DestinationDataProvider;
import com.sap.conn.jco.ext.DestinationDataEventListener;

import java.util.Properties;

public class JcoDestinationDataProvider implements DestinationDataProvider {
    private static final String SAP_ASHOST_ENV = "SAP_ASHOST";
    private static final String SAP_SYSNR_ENV = "SAP_SYSNR";
    private static final String SAP_CLIENT_ENV = "SAP_CLIENT";
    private static final String SAP_USER_ENV = "SAP_USER";
    private static final String SAP_PASSWORD_ENV = "SAP_PASSWORD";

    public Properties getDestinationProperties(String target) {
        Properties connectProperties = new Properties();

        String ashost = System.getenv(SAP_ASHOST_ENV);
        connectProperties.setProperty(DestinationDataProvider.JCO_ASHOST, ashost);

        String sysnr = System.getenv(SAP_SYSNR_ENV);
        connectProperties.setProperty(DestinationDataProvider.JCO_SYSNR, sysnr);

        String client = System.getenv(SAP_CLIENT_ENV);
        connectProperties.setProperty(DestinationDataProvider.JCO_CLIENT, client);

        String user = System.getenv(SAP_USER_ENV);
        connectProperties.setProperty(DestinationDataProvider.JCO_USER, user);

        String password = System.getenv(SAP_PASSWORD_ENV);
        connectProperties.setProperty(DestinationDataProvider.JCO_PASSWD, password);

        connectProperties.setProperty(DestinationDataProvider.JCO_LANG, "E");

        return connectProperties;
    }

    public boolean supportsEvents() {
        return false;
    }

    public void setDestinationDataEventListener(DestinationDataEventListener listener) {
        // nop
    }
}
