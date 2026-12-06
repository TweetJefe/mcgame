$env:JAVA_HOME='C:\Users\Aleksandr\.jdks\ms-21.0.13.0.2'
Set-Location -LiteralPath 'C:\Users\Aleksandr\IdeaProjects\Moba Chess'
& '.\gradlew.bat' ':client-libgdx:run' '-PfinalFiveUiSmoke=true' '-Pticket=alice-local' '-PserverUrl=wss://localhost:8765/ws' '-PtrustStore=C:/Users/Aleksandr/PycharmProjects/ChessGameServerPy/.local/tls/truststore.p12' '-PfinalFiveCapture=C:/Users/Aleksandr/IdeaProjects/Moba Chess/.local/final-alice.png' '--console=plain' *> 'C:\Users\Aleksandr\IdeaProjects\Moba Chess\.local\final-alice.log'
exit $LASTEXITCODE
