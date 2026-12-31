package com.jchuang.big2.tools;

import com.android.uiautomator.testrunner.UiAutomatorTestCase;
import com.android.uiautomator.core.Configurator;
import android.os.SystemClock;
import android.os.Bundle;
import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import java.util.regex.*;

/** Device-local fresh hierarchy checks. Run only on an explicitly selected test device. */
public class TeaUiTest extends UiAutomatorTestCase {
    private final File dump=new File(android.os.Environment.getDataDirectory(),"local/tmp/tea-uia.xml");
    @Override protected void setUp() throws Exception {
        super.setUp();
        dump.getParentFile().mkdirs();
        Configurator.getInstance().setWaitForIdleTimeout(100).setWaitForSelectorTimeout(1500);
    }
    private Document ui() throws Exception {
        getUiDevice().dumpWindowHierarchy("tea-uia.xml");
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(dump);
    }
    private Element find(Document doc,String text) {
        NodeList nodes=doc.getElementsByTagName("node");
        for(int i=0;i<nodes.getLength();i++){
            Element e=(Element)nodes.item(i);
            if(!"com.jchuang.big2".equals(e.getAttribute("package")))continue;
            if(text.equals(e.getAttribute("text"))||text.equals(e.getAttribute("content-desc")))return e;
        }
        return null;
    }
    private boolean tap(Document doc,String text) throws Exception {
        Element e=find(doc,text);
        if(e==null)return false;
        while(!"true".equals(e.getAttribute("clickable"))){
            if(!(e.getParentNode() instanceof Element))return false;
            e=(Element)e.getParentNode();
        }
        if(!"true".equals(e.getAttribute("enabled")))return false;
        Matcher b=Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]").matcher(e.getAttribute("bounds"));
        if(!b.matches())return false;
        int x1=Integer.parseInt(b.group(1)),y1=Integer.parseInt(b.group(2));
        int x2=Integer.parseInt(b.group(3)),y2=Integer.parseInt(b.group(4));
        if(x2<=x1||y2<=y1)return false;
        getUiDevice().click((x1+x2)/2,(y1+y2)/2);
        SystemClock.sleep(100);
        return true;
    }
    private boolean ownTurn(Document doc){return find(doc,"輪到您出牌")!=null||find(doc,"沒有可壓過的牌，可 Pass")!=null;}
    private String firstHandCard(Document doc){
        NodeList nodes=doc.getElementsByTagName("node");
        for(int i=0;i<nodes.getLength();i++){
            Element e=(Element)nodes.item(i);
            if(!e.getAttribute("content-desc").startsWith("選牌 "))continue;
            Node parent=e.getParentNode();
            while(parent instanceof Element){
                if("android.widget.HorizontalScrollView".equals(((Element)parent).getAttribute("class")))return e.getAttribute("content-desc");
                parent=parent.getParentNode();
            }
        }
        return null;
    }
    private void progress(String text){Bundle b=new Bundle();b.putString("stream",text+"\n");getAutomationSupport().sendStatus(0,b);}
    public void testBenchmark() throws Exception {
        int count=Integer.parseInt(getParams().getString("count","30"));
        Document doc=ui();assertTrue("Own turn required",ownTurn(doc));
        tap(doc,"取消");
        String card=firstHandCard(ui());assertNotNull(card);
        for(int i=0;i<count;i++){
            assertTrue("Card disappeared",tap(ui(),card));
            assertTrue("Cancel disabled",tap(ui(),"取消"));
            if(i%5==4)progress("selection pairs="+(i+1));
        }
    }
    public void testPlay() throws Exception {
        long end=SystemClock.uptimeMillis()+Long.parseLong(getParams().getString("seconds","600"))*1000;
        int actions=0;
        while(SystemClock.uptimeMillis()<end){
            Document doc=ui();
            if(find(doc,"您贏了！")!=null||find(doc,"下局再挑戰")!=null){progress("natural game end; actions="+actions);return;}
            if(find(doc,"本局中止")!=null)fail("Game aborted");
            if(tap(doc,"知道了"))continue;
            if(ownTurn(doc)){
                if(tap(doc,"出牌")||tap(doc,"Pass")){actions++;progress("player actions="+actions);}
            }
            SystemClock.sleep(250);
        }
        fail("Game did not finish before timeout");
    }
    public void testSoak() throws Exception {
        long duration=Long.parseLong(getParams().getString("seconds","1200"))*1000;
        long start=SystemClock.uptimeMillis(),lastLog=start;
        int pairs=0;
        while(SystemClock.uptimeMillis()-start<duration){
            Document doc=ui();assertTrue("Own turn changed during soak",ownTurn(doc));
            tap(doc,"取消");String card=firstHandCard(ui());assertNotNull(card);
            assertTrue(tap(ui(),card));assertTrue(tap(ui(),"取消"));pairs++;
            if(SystemClock.uptimeMillis()-lastLog>=60000){lastLog=SystemClock.uptimeMillis();progress("soak seconds="+((lastLog-start)/1000)+" pairs="+pairs);}
            SystemClock.sleep(3000);
        }
        progress("soak complete; pairs="+pairs);
    }
    public void testPractice() throws Exception {
        String[][] hands={{"3♣"},{"5♣","5♦"},{"3♣","4♦","5♥","6♠","7♣"},
            {"4♣","4♦","4♥","5♣","5♦"},{"3♣","3♦","3♥","3♠","8♣"},
            {"3♣","4♣","5♣","6♣","7♣"},{}};
        for(int lesson=0;lesson<hands.length;lesson++){
            assertNotNull("Wrong lesson",find(ui(),"新手練習 "+(lesson+1)+"/7"));
            for(String card:hands[lesson])assertTrue("Missing "+card,tap(ui(),"選牌 "+card));
            assertTrue(tap(ui(),lesson==6?"練習 Pass":"檢查選牌"));
            Document doc=ui();boolean correct=false;
            NodeList nodes=doc.getElementsByTagName("node");
            for(int i=0;i<nodes.getLength();i++)if(((Element)nodes.item(i)).getAttribute("text").startsWith("答對了！"))correct=true;
            assertTrue("Practice answer failed",correct);progress("practice correct="+(lesson+1));
            if(lesson<6)assertTrue(tap(ui(),"下一題"));
        }
    }
}
