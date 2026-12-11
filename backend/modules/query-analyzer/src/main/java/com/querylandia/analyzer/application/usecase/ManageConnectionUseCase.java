package com.querylandia.analyzer.application.usecase;

import com.querylandia.analyzer.application.port.out.ExternalConnectionPort;
import com.querylandia.contracts.ConnectionStatusDto;
import com.querylandia.contracts.ExternalConnectionRequest;

public class ManageConnectionUseCase {

    private final ExternalConnectionPort externalConnectionPort;

    public ManageConnectionUseCase(ExternalConnectionPort externalConnectionPort) {
        this.externalConnectionPort = externalConnectionPort;
    }

    public ConnectionStatusDto currentStatus() {
        return externalConnectionPort.currentStatus();
    }

    public ConnectionStatusDto connect(ExternalConnectionRequest request) {
        return externalConnectionPort.connectExternal(request);
    }

    public ConnectionStatusDto disconnect() {
        return externalConnectionPort.disconnectToSandbox();
    }
}
