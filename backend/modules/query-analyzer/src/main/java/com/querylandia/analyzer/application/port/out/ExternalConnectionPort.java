package com.querylandia.analyzer.application.port.out;

import com.querylandia.contracts.ConnectionStatusDto;
import com.querylandia.contracts.ExternalConnectionRequest;

public interface ExternalConnectionPort {

    ConnectionStatusDto currentStatus();

    ConnectionStatusDto connectExternal(ExternalConnectionRequest request);

    ConnectionStatusDto disconnectToSandbox();
}
