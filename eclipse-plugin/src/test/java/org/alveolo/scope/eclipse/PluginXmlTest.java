package org.alveolo.scope.eclipse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

final class PluginXmlTest {
  @Test
  void declaresProblemMarkerUsingEclipseMarkerExtensionShape() throws Exception {
    Document document = pluginXml();
    var xpath = XPathFactory.newInstance().newXPath();
    Element extension = (Element) xpath.evaluate(
        "/plugin/extension[@point='org.eclipse.core.resources.markers']",
        document,
        XPathConstants.NODE);

    assertNotNull(extension);
    assertEquals("mutationProblem", extension.getAttribute("id"));
    assertEquals(
        "org.eclipse.core.resources.problemmarker",
        xpath.evaluate("super/@type", extension));
    assertEquals("true", xpath.evaluate("persistent/@value", extension));
    assertEquals("code", xpath.evaluate("attribute/@name", extension));
  }

  @Test
  void declaresNatureBoundBuilder() throws Exception {
    Document document = pluginXml();
    var xpath = XPathFactory.newInstance().newXPath();

    Element builder = (Element) xpath.evaluate(
        "/plugin/extension[@point='org.eclipse.core.resources.builders']",
        document,
        XPathConstants.NODE);
    assertNotNull(builder);
    assertEquals("builder", builder.getAttribute("id"));
    assertEquals(
        "true",
        xpath.evaluate("builder/@hasNature", builder));
    assertEquals(
        AlveoloScopeBuilder.class.getName(),
        xpath.evaluate("builder/run/@class", builder));

    Element nature = (Element) xpath.evaluate(
        "/plugin/extension[@point='org.eclipse.core.resources.natures']",
        document,
        XPathConstants.NODE);
    assertNotNull(nature);
    assertEquals("nature", nature.getAttribute("id"));
    assertEquals(
        AlveoloScopeNature.class.getName(),
        xpath.evaluate("runtime/run/@class", nature));
    assertEquals(
        AlveoloScopeEclipse.BUILDER_ID,
        xpath.evaluate("builder/@id", nature));
  }

  @Test
  void declaresMavenProjectConfigurator() throws Exception {
    Document document = pluginXml();
    var xpath = XPathFactory.newInstance().newXPath();

    Element extension = (Element) xpath.evaluate(
        "/plugin/extension[@point='org.eclipse.m2e.core.projectConfigurators']",
        document,
        XPathConstants.NODE);
    assertNotNull(extension);
    assertEquals(
        AlveoloScopeEclipse.MAVEN_CONFIGURATOR_ID,
        xpath.evaluate("configurator/@id", extension));
    assertEquals(
        AlveoloScopeMavenProjectConfigurator.class.getName(),
        xpath.evaluate("configurator/@class", extension));
    assertEquals(
        "org.eclipse.m2e.jdt.javaConfigurator?",
        xpath.evaluate("configurator/@runsAfter", extension));

    Element metadataSource = (Element) xpath.evaluate(
        "/plugin/extension[@point='org.eclipse.m2e.core.lifecycleMappingMetadataSource']",
        document,
        XPathConstants.NODE);
    assertNotNull(metadataSource);

    Element listener = (Element) xpath.evaluate(
        "/plugin/extension[@point='org.eclipse.m2e.core.mavenProjectChangedListeners']",
        document,
        XPathConstants.NODE);
    assertNotNull(listener);
    assertEquals(
        AlveoloScopeMavenProjectListener.class.getName(),
        xpath.evaluate("listener/@class", listener));
  }

  @Test
  void mapsMavenPluginCheckGoalToConfigurator() throws Exception {
    Document document = xmlResource("lifecycle-mapping-metadata.xml");
    var xpath = XPathFactory.newInstance().newXPath();

    Element execution = (Element) xpath.evaluate(
        "/lifecycleMappingMetadata/pluginExecutions/pluginExecution",
        document,
        XPathConstants.NODE);
    assertNotNull(execution);
    assertEquals(
        AlveoloScopeMaven.PLUGIN_GROUP_ID,
        xpath.evaluate("pluginExecutionFilter/groupId", execution));
    assertEquals(
        AlveoloScopeMaven.PLUGIN_ARTIFACT_ID,
        xpath.evaluate("pluginExecutionFilter/artifactId", execution));
    assertEquals(
        "[0.0.1,)",
        xpath.evaluate("pluginExecutionFilter/versionRange", execution));
    assertEquals(
        AlveoloScopeMaven.CHECK_GOAL,
        xpath.evaluate("pluginExecutionFilter/goals/goal", execution));
    assertEquals(
        AlveoloScopeEclipse.MAVEN_CONFIGURATOR_ID,
        xpath.evaluate("action/configurator/id", execution));
  }

  private static Document pluginXml() throws Exception {
    return xmlResource("plugin.xml");
  }

  private static Document xmlResource(String name) throws Exception {
    var resource = PluginXmlTest.class.getClassLoader().getResource(name);
    assertNotNull(resource);

    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    return factory.newDocumentBuilder().parse(resource.openStream());
  }
}
