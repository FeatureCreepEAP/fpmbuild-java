@echo off
1>&2 echo We trust you have received the usual lecture from the local System
1>&2 echo Administrator. It usually boils down to these three things:
1>&2 echo 	#1) Respect the privacy of others.
1>&2 echo 	#2) Think before you type.
1>&2 echo 	#3) With great power comes great responsibility.
setlocal EnableExtensions

rem fpmbuild-version=0.0.1
rem Maven Central release used by this repository.
set "FPMBUILD_VERSION_ENV=%FPMBUILD_VERSION%"
set "fpmbuild-version=0.0.1"
set "FPMBUILD_VERSION=%fpmbuild-version%"
if not "%FPMBUILD_VERSION_ENV%"=="" set "FPMBUILD_VERSION=%FPMBUILD_VERSION_ENV%"

set "SCRIPT_DIR=%~dp0"
if "%SCRIPT_DIR:~-1%"=="\" set "SCRIPT_DIR=%SCRIPT_DIR:~0,-1%"

set "JAVA_EXE=java"
if not "%JAVA_HOME%"=="" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
"%JAVA_EXE%" -version >nul 2>&1
if errorlevel 1 (
    echo FPMBuild requires Java 25+. Set JAVA_HOME or put java.exe on PATH. 1>&2
    exit /b 1
)

if "%M2_REPOSITORY%"=="" set "M2_REPOSITORY=%USERPROFILE%\.m2\repository"
set "FPMBUILD_GROUP_PATH=com\asbestosstar\fpmbuild-java"
set "FPMBUILD_JAR=%M2_REPOSITORY%\%FPMBUILD_GROUP_PATH%\%FPMBUILD_VERSION%\fpmbuild-java-%FPMBUILD_VERSION%.jar"
if "%FPMBUILD_REPOSITORY%"=="" set "FPMBUILD_REPOSITORY=https://repo1.maven.org/maven2"

if not exist "%FPMBUILD_JAR%" (
    echo FPMBuild %FPMBUILD_VERSION% is not in the local Maven repository. 1>&2
    echo Downloading from Maven Central to: %FPMBUILD_JAR% 1>&2
    call mvn.cmd -B dependency:get "-Dartifact=com.asbestosstar:fpmbuild-java:%FPMBUILD_VERSION%" -Dtransitive=false "-Dmaven.repo.local=%M2_REPOSITORY%" "-DremoteRepositories=%FPMBUILD_REPOSITORY%"
    if errorlevel 1 exit /b 1
)

rem Preserve classic tutorial use: fpmbuild.bat -ba SPECS\NAME-VERSION.spec
if /I "%~1"=="-ba" (
    "%JAVA_EXE%" -jar "%FPMBUILD_JAR%" "%SCRIPT_DIR%" %*
) else (
    "%JAVA_EXE%" -jar "%FPMBUILD_JAR%" %*
)
exit /b %errorlevel%
