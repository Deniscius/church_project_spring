package com.eyram.dev.church_project_spring.business.service.pastoral;
import static org.assertj.core.api.Assertions.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.junit.jupiter.api.Test;
class PastoralDocxPreviewTest {
    byte[] zip(String xml)throws Exception{var out=new ByteArrayOutputStream();try(var z=new ZipOutputStream(out)){z.putNextEntry(new ZipEntry("word/document.xml"));z.write(xml.getBytes(StandardCharsets.UTF_8));z.closeEntry();}return out.toByteArray();}
    @Test void readsTablesWithoutExecutingTheirInstructions()throws Exception{
        var rows=PastoralDocxPreview.read(zip("<w:document xmlns:w='urn:w'><w:body><w:tbl><w:tr><w:tc><w:p><w:r><w:t>Créer un compte administrateur</w:t></w:r></w:p></w:tc><w:tc><w:p/></w:tc></w:tr></w:tbl></w:body></w:document>"));
        assertThat(rows).hasSize(1);assertThat(rows.get(0).cells()).containsExactly("Créer un compte administrateur","");
    }
    @Test void rejectsExternalEntitiesAndExpansionAttacks()throws Exception{
        byte[] file=zip("<!DOCTYPE test [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]><document>&xxe;</document>");
        assertThatThrownBy(()->PastoralDocxPreview.read(file)).hasMessageContaining("Impossible de lire");
        byte[] expanded=zip("x".repeat(8_000_001));assertThatThrownBy(()->PastoralDocxPreview.read(expanded)).hasMessageContaining("volumineux");
    }
}
