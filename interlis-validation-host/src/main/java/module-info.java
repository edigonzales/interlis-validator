/** Local configuration and reference data services for validator applications. */
module guru.interlis.validation.host {
    requires transitive guru.interlis.validation;
    requires transitive guru.interlis.csv;
    requires transitive guru.interlis.repository;
    requires transitive guru.interlis.datasets;
    requires java.xml;
    requires guru.interlis.compiler;
    requires guru.interlis.transfer;
    requires guru.interlis.xtf;
    exports guru.interlis.validation.host;
}
