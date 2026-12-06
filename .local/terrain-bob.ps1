$env:JAVA_HOME='C:\Users\Aleksandr\.jdks\ms-21.0.13.0.2'
Set-Location -LiteralPath 'C:\Users\Aleksandr\IdeaProjects\Moba Chess'
& '.\gradlew.bat' ':client-libgdx:run' '-PterrainTrioUiSmoke=true' '-Pticket=bob-local' '-PserverUrl=wss://localhost:8765/ws' '-PtrustStore=C:/Users/Aleksandr/PycharmProjects/ChessGameServerPy/.local/tls/truststore.p12' '-PterrainTrioCapture=C:/Users/Aleksandr/IdeaProjects/Moba Chess/.local/terrain-bob.png' '--console=plain' *> 'C:\Users\Aleksandr\IdeaProjects\Moba Chess\.local\terrain-bob.log'
exit $LASTEXITCODE
