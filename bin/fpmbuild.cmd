@echo off
1>&2 echo We trust you have received the usual lecture from the local System
1>&2 echo Administrator. It usually boils down to these three things:
1>&2 echo 	#1) Respect the privacy of others.
1>&2 echo 	#2) Think before you type.
1>&2 echo 	#3) With great power comes great responsibility.
setlocal
set JAR=%~dp0..\target\fpmbuild-java-0.0.1-SNAPSHOT.jar
if not "%FPMBUILD_JAR%"=="" set JAR=%FPMBUILD_JAR%
java -jar "%JAR%" %*
