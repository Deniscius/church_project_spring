package com.eyram.dev.church_project_spring.business.service.pastoral;

import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Bounded, read-only extraction. No Word instruction or relationship is executed. */
public final class PastoralDocxPreview {
    private PastoralDocxPreview() {}
    public record Row(int table,int line,List<String> cells) {}
    public static List<Row> read(byte[] bytes){
        if(bytes.length==0||bytes.length>2_000_000)throw new BusinessRuleException("Choisissez un fichier DOCX de 2 Mo maximum.");
        try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))){
            byte[] xml=null;long expanded=0;int entries=0;
            for(ZipEntry entry;(entry=zip.getNextEntry())!=null;){
                if(++entries>300)throw new BusinessRuleException("Archive Word trop complexe.");
                var output=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;
                while((count=zip.read(buffer))!=-1){expanded+=count;if(expanded>8_000_000)throw new BusinessRuleException("Document Word décompressé trop volumineux.");if(entry.getName().equals("word/document.xml"))output.write(buffer,0,count);}
                if(entry.getName().equals("word/document.xml")){if(xml!=null)throw new BusinessRuleException("Document Word ambigu.");xml=output.toByteArray();}
            }
            if(xml==null)throw new BusinessRuleException("Le fichier ne contient pas de document Word valide.");
            // Streaming avoids building a large DOM beside the Spring application heap.
            var factory=javax.xml.stream.XMLInputFactory.newFactory();
            factory.setProperty(javax.xml.stream.XMLInputFactory.SUPPORT_DTD,false);
            factory.setProperty("javax.xml.stream.isSupportingExternalEntities",false);
            factory.setXMLResolver((publicId,systemId,base,namespace)->{throw new javax.xml.stream.XMLStreamException("External resources forbidden");});
            var reader=factory.createXMLStreamReader(new ByteArrayInputStream(xml));
            var rows=new ArrayList<Row>();var cells=new ArrayList<String>();var text=new StringBuilder();
            int table=0,line=0,depth=0;boolean inRow=false,inCell=false,inText=false;
            try{while(reader.hasNext()){
                int event=reader.next();
                if(event==javax.xml.stream.XMLStreamConstants.DTD||event==javax.xml.stream.XMLStreamConstants.ENTITY_REFERENCE)throw new BusinessRuleException("Impossible de lire ce DOCX : les entités XML sont interdites.");
                if(event==javax.xml.stream.XMLStreamConstants.START_ELEMENT){
                    switch(reader.getLocalName()){
                        case "tbl"->{if(++depth>1)throw new BusinessRuleException("Les tableaux imbriqués doivent être séparés avant reprise.");table++;line=0;}
                        case "tr"->{if(depth==1){inRow=true;line++;cells.clear();}}
                        case "tc"->{if(inRow){inCell=true;text.setLength(0);}}
                        case "t"->{if(inCell){inText=true;if(text.length()>0)text.append(' ');}}
                    }
                }else if(event==javax.xml.stream.XMLStreamConstants.CHARACTERS&&inText){
                    text.append(reader.getText());if(text.length()>2000)throw new BusinessRuleException("Une cellule dépasse 2 000 caractères.");
                }else if(event==javax.xml.stream.XMLStreamConstants.END_ELEMENT){
                    switch(reader.getLocalName()){
                        case "t"->inText=false;
                        case "tc"->{if(inCell){cells.add(text.toString().trim());inCell=false;if(cells.size()>50)throw new BusinessRuleException("Un tableau dépasse 50 colonnes.");}}
                        case "tr"->{if(inRow){if(cells.stream().anyMatch(cell->!cell.isBlank()))rows.add(new Row(table,line,List.copyOf(cells)));inRow=false;if(rows.size()>1000)throw new BusinessRuleException("Le document dépasse 1 000 lignes. Séparez les tableaux avant import.");}}
                        case "tbl"->depth--;
                    }
                }
            }}finally{reader.close();}
            return List.copyOf(rows);
        }catch(BusinessRuleException ex){throw ex;}catch(Exception ex){throw new BusinessRuleException("Impossible de lire ce DOCX. Aucun enregistrement n’a été créé.");}
    }
}
