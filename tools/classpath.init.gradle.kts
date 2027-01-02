// For compare-versions.sh: writes where the classes of this version and of all it needs are, also for versions that have no such task.
allprojects {
    afterEvaluate {
        val files = the<SourceSetContainer>()["main"].runtimeClasspath
        val into = layout.buildDirectory.file("classpath.txt")
        tasks.register("classpathForMeasuring") {
            inputs.files(files)
            doLast { into.get().asFile.writeText(files.asPath.replace('\\', '/')) }
        }
    }
}
