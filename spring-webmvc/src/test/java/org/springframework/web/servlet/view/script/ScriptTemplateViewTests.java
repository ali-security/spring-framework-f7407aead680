/*
 * Copyright 2002-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.springframework.web.servlet.view.script;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.script.Invocable;
import javax.script.ScriptEngine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.DirectFieldAccessor;
import org.springframework.context.ApplicationContextException;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.testfixture.servlet.MockHttpServletRequest;
import org.springframework.web.testfixture.servlet.MockHttpServletResponse;
import org.springframework.web.testfixture.servlet.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.InstanceOfAssertFactories.BOOLEAN;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link ScriptTemplateView}.
 */
public class ScriptTemplateViewTests {

	private static final String CLASSPATH_SCRIPT_LOCATION = "classpath:org/springframework/web/servlet/view/script/";

	private static final String OUTSIDE_LOCATION = "classpath:org/springframework/web/servlet/view/testviews.properties";

	private ScriptTemplateView view;

	private ScriptTemplateConfigurer configurer;

	private StaticWebApplicationContext wac;


	@BeforeEach
	public void setup() {
		this.configurer = new ScriptTemplateConfigurer();
		this.wac = new StaticWebApplicationContext();
		this.wac.getBeanFactory().registerSingleton("scriptTemplateConfigurer", this.configurer);
		this.view = new ScriptTemplateView();
	}


	@Test
	public void missingTemplate() throws Exception {
		MockServletContext servletContext = new MockServletContext();
		this.wac.setServletContext(servletContext);
		this.wac.refresh();
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script/");
		this.view.setUrl("missing.txt");
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.configurer.setRenderFunction("render");
		this.view.setApplicationContext(this.wac);
		assertThat(this.view.checkResource(Locale.ENGLISH)).isFalse();
	}

	@Test
	public void missingScriptTemplateConfig() {
		assertThatExceptionOfType(ApplicationContextException.class).isThrownBy(() ->
						this.view.setApplicationContext(new StaticApplicationContext()))
				.withMessageContaining("ScriptTemplateConfig");
	}

	@Test
	public void detectScriptTemplateConfigWithEngine() {
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		this.configurer.setEngine(engine);
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");
		this.configurer.setContentType(MediaType.TEXT_PLAIN_VALUE);
		this.configurer.setCharset(StandardCharsets.ISO_8859_1);
		this.configurer.setSharedEngine(true);

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.wac);
		assertThat(accessor.getPropertyValue("engine")).isEqualTo(engine);
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("contentType")).isEqualTo(MediaType.TEXT_PLAIN_VALUE);
		assertThat(accessor.getPropertyValue("charset")).isEqualTo(StandardCharsets.ISO_8859_1);
		assertThat(accessor.getPropertyValue("sharedEngine")).asInstanceOf(BOOLEAN).isTrue();
	}

	@Test
	public void detectScriptTemplateConfigWithEngineName() {
		this.configurer.setEngineName("jython");
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.wac);
		assertThat(accessor.getPropertyValue("engineName")).isEqualTo("jython");
		assertThat(accessor.getPropertyValue("engine")).isNotNull();
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("contentType")).isEqualTo(MediaType.TEXT_HTML_VALUE);
		assertThat(accessor.getPropertyValue("charset")).isEqualTo(StandardCharsets.UTF_8);
	}

	@Test
	public void customEngineAndRenderFunction() {
		ScriptEngine engine = mock(InvocableScriptEngine.class);
		given(engine.get("key")).willReturn("value");
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setApplicationContext(this.wac);
		engine = this.view.getEngine();
		assertThat(engine).isNotNull();
		assertThat(engine.get("key")).isEqualTo("value");
		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		assertThat(accessor.getPropertyValue("renderObject")).isNull();
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("charset")).isEqualTo(StandardCharsets.UTF_8);
	}

	@Test
	public void nonSharedEngine() throws Exception {
		int iterations = 20;
		this.view.setEngineName("jython");
		this.view.setRenderFunction("render");
		this.view.setSharedEngine(false);
		this.view.setApplicationContext(this.wac);
		ExecutorService executor = Executors.newFixedThreadPool(4);
		List<Future<Boolean>> results = new ArrayList<>();
		for (int i = 0; i < iterations; i++) {
			results.add(executor.submit(() -> view.getEngine() != null));
		}
		assertThat(results.size()).isEqualTo(iterations);
		for (int i = 0; i < iterations; i++) {
			assertThat((boolean) results.get(i).get()).isTrue();
		}
		executor.shutdown();
	}

	@Test
	public void nonInvocableScriptEngine() {
		this.view.setEngine(mock(ScriptEngine.class));
		this.view.setApplicationContext(this.wac);
	}

	@Test
	public void nonInvocableScriptEngineWithRenderFunction() {
		this.view.setEngine(mock(ScriptEngine.class));
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
				this.view.setApplicationContext(this.wac));
	}

	@Test
	public void engineAndEngineNameBothDefined() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setEngineName("test");
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.wac))
				.withMessageContaining("You should define either 'engine', 'engineSupplier', or 'engineName'.");
	}

	@Test  // gh-23258
	public void engineAndEngineSupplierBothDefined() {
		ScriptEngine engine = mock(InvocableScriptEngine.class);
		this.view.setEngineSupplier(() -> engine);
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.wac))
				.withMessageContaining("You should define either 'engine', 'engineSupplier', or 'engineName'.");
	}

	@Test  // gh-23258
	public void engineNameAndEngineSupplierBothDefined() {
		this.view.setEngineSupplier(() -> mock(InvocableScriptEngine.class));
		this.view.setEngineName("test");
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.wac))
				.withMessageContaining("You should define either 'engine', 'engineSupplier', or 'engineName'.");
	}

	@Test
	public void engineSetterAndNonSharedEngine() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setSharedEngine(false);
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.wac))
				.withMessageContaining("sharedEngine");
	}

	@Test // SPR-14210
	public void resourceLoaderPath() throws Exception {
		MockServletContext servletContext = new MockServletContext();
		this.wac.setServletContext(servletContext);
		this.wac.refresh();
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(DispatcherServlet.WEB_APPLICATION_CONTEXT_ATTRIBUTE, this.wac);
		MockHttpServletResponse response = new MockHttpServletResponse();
		Map<String, Object> model = new HashMap<>();
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		given(engine.invokeFunction(any(), any(), any(), any())).willReturn("foo");
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setApplicationContext(this.wac);
		this.view.setUrl("org/springframework/web/servlet/view/script/empty.txt");
		this.view.render(model, request, response);
		assertThat(response.getContentAsString()).isEqualTo("foo");
		DirectFieldAccessor viewAccessor = new DirectFieldAccessor(this.view);
		String[] resourceLoaderPaths = (String[]) viewAccessor.getPropertyValue("resourceLoaderPaths");
		assertThat(resourceLoaderPaths).containsExactly("classpath:");

		response = new MockHttpServletResponse();
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script/");
		this.view.setUrl("empty.txt");
		this.view.render(model, request, response);
		assertThat(response.getContentAsString()).isEqualTo("foo");
		resourceLoaderPaths = (String[]) viewAccessor.getPropertyValue("resourceLoaderPaths");
		assertThat(resourceLoaderPaths).containsExactly("classpath:org/springframework/web/servlet/view/script/");

		response = new MockHttpServletResponse();
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script");
		this.view.setUrl("empty.txt");
		this.view.render(model, request, response);
		assertThat(response.getContentAsString()).isEqualTo("foo");
		resourceLoaderPaths = (String[]) viewAccessor.getPropertyValue("resourceLoaderPaths");
		assertThat(resourceLoaderPaths).containsExactly("classpath:org/springframework/web/servlet/view/script/");
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsRelativeTraversal() {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);

		// The traversal target exists, one level above the configured location
		assertThat(this.wac.getResource(OUTSIDE_LOCATION).exists()).isTrue();
		assertThat(this.view.getResource("empty.txt")).isNotNull();
		assertThat(this.view.getResource("jython/template.html")).isNotNull();

		assertThat(this.view.getResource("../testviews.properties")).isNull();
		assertThat(this.view.getResource("jython/../../testviews.properties")).isNull();
		assertThat(this.view.getResource("/../testviews.properties")).isNull();
		assertThat(this.view.getResource("  /  /../testviews.properties")).isNull();
		assertThat(this.view.getResource("..\\testviews.properties")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsTraversalWithFileLocation() {
		initViewWithResourceLoaderPath(scriptDirectoryUrl());

		assertThat(this.view.getResource("empty.txt")).isNotNull();

		assertThat(this.view.getResource("../testviews.properties")).isNull();
		assertThat(this.view.getResource("%2e%2e/testviews.properties")).isNull();
		assertThat(this.view.getResource("%252e%252e/testviews.properties")).isNull();
		assertThat(this.view.getResource("..%2ftestviews.properties")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsUrlLocations() throws Exception {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);
		String outsideUrl = this.wac.getResource(OUTSIDE_LOCATION).getURL().toString();

		assertThat(this.view.getResource(OUTSIDE_LOCATION)).isNull();
		assertThat(this.view.getResource(outsideUrl)).isNull();
		assertThat(this.view.getResource("/" + outsideUrl)).isNull();
		assertThat(this.view.getResource("url:" + outsideUrl)).isNull();
		assertThat(this.view.getResource("file:/etc/passwd")).isNull();
		assertThat(this.view.getResource("url:file:/etc/passwd")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsWebInfAndMetaInfLocations() {
		initViewWithResourceLoaderPath("classpath:org/springframework/web/context/," +
				"classpath:org/springframework/web/servlet/resource/,classpath:");

		// The protected resources exist under the configured locations
		assertThat(this.wac.getResource("classpath:org/springframework/web/context/WEB-INF/web.xml").exists()).isTrue();
		assertThat(this.wac.getResource("classpath:org/springframework/web/servlet/resource/" +
				"META-INF/resources/webjars/foo/2.3/foo.txt").exists()).isTrue();
		assertThat(this.wac.getResource("classpath:META-INF/MANIFEST.MF").exists()).isTrue();

		assertThat(this.view.getResource("WEB-INF/web.xml")).isNull();
		assertThat(this.view.getResource("/WEB-INF/web.xml")).isNull();
		assertThat(this.view.getResource("%57EB-INF/web.xml")).isNull();
		assertThat(this.view.getResource("META-INF/resources/webjars/foo/2.3/foo.txt")).isNull();
		assertThat(this.view.getResource("META-INF/MANIFEST.MF")).isNull();
		assertThat(this.view.getResource("/META-INF/MANIFEST.MF")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceWithWebInfResourceLoaderPath() {
		this.wac.setServletContext(new MockServletContext("org/springframework/web/context"));
		this.wac.refresh();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath("/WEB-INF/");
		this.view.setApplicationContext(this.wac);

		// The checks apply to the template location, not to the configured resource loader path
		assertThat(this.view.getResource("web.xml")).isNotNull();
		assertThat(this.view.getResource("resources/messageSource.xml")).isNotNull();

		assertThat(this.view.getResource("../WEB-INF/web.xml")).isNull();
		assertThat(this.view.getResource("resources/../../WEB-INF/web.xml")).isNull();
	}

	@Test  // CVE-2026-22737
	public void renderRejectsTraversalTemplateUrl() throws Exception {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);

		this.view.setUrl("../testviews.properties");
		assertThat(this.view.checkResource(Locale.ENGLISH)).isFalse();
		assertThatIllegalStateException()
				.isThrownBy(() -> this.view.getTemplate("../testviews.properties"))
				.withMessageContaining("not found");

		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(DispatcherServlet.WEB_APPLICATION_CONTEXT_ATTRIBUTE, this.wac);
		assertThatIllegalStateException()
				.isThrownBy(() -> this.view.render(new HashMap<>(), request, new MockHttpServletResponse()))
				.withMessageContaining("not found");
	}

	@Test  // CVE-2026-22737
	public void scriptsWithTraversalLocationAreNotLoaded() {
		this.wac.setServletContext(new MockServletContext());
		this.wac.refresh();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);
		this.view.setScripts("../testviews.properties");

		assertThatIllegalStateException()
				.isThrownBy(() -> this.view.setApplicationContext(this.wac))
				.withMessageContaining("not found");
	}

	@Test // SPR-13379
	public void contentType() throws Exception {
		MockServletContext servletContext = new MockServletContext();
		this.wac.setServletContext(servletContext);
		this.wac.refresh();
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(DispatcherServlet.WEB_APPLICATION_CONTEXT_ATTRIBUTE, this.wac);
		MockHttpServletResponse response = new MockHttpServletResponse();
		Map<String, Object> model = new HashMap<>();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script/");
		this.view.setUrl("empty.txt");
		this.view.setApplicationContext(this.wac);

		this.view.render(model, request, response);
		assertThat(response.getHeader(HttpHeaders.CONTENT_TYPE)).isEqualTo((MediaType.TEXT_HTML_VALUE + ";charset=" +
				StandardCharsets.UTF_8));

		response = new MockHttpServletResponse();
		this.view.setContentType(MediaType.TEXT_PLAIN_VALUE);
		this.view.render(model, request, response);
		assertThat(response.getHeader(HttpHeaders.CONTENT_TYPE)).isEqualTo((MediaType.TEXT_PLAIN_VALUE + ";charset=" +
				StandardCharsets.UTF_8));

		response = new MockHttpServletResponse();
		this.view.setCharset(StandardCharsets.ISO_8859_1);
		this.view.render(model, request, response);
		assertThat(response.getHeader(HttpHeaders.CONTENT_TYPE)).isEqualTo((MediaType.TEXT_PLAIN_VALUE + ";charset=" +
				StandardCharsets.ISO_8859_1));

	}

	@Test  // gh-23258
	public void engineSupplierWithSharedEngine() {
		this.configurer.setEngineSupplier(() -> mock(InvocableScriptEngine.class));
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");
		this.configurer.setSharedEngine(true);

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.wac);
		ScriptEngine engine1 = this.view.getEngine();
		ScriptEngine engine2 = this.view.getEngine();
		assertThat(engine1).isNotNull();
		assertThat(engine2).isNotNull();
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("sharedEngine")).asInstanceOf(BOOLEAN).isTrue();
	}

	@Test  // gh-23258
	public void engineSupplierWithNonSharedEngine() {
		this.configurer.setEngineSupplier(() -> mock(InvocableScriptEngine.class));
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");
		this.configurer.setSharedEngine(false);

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.wac);
		ScriptEngine engine1 = this.view.getEngine();
		ScriptEngine engine2 = this.view.getEngine();
		assertThat(engine1).isNotNull();
		assertThat(engine2).isNotNull();
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("sharedEngine")).asInstanceOf(BOOLEAN).isFalse();
	}

	private void initViewWithResourceLoaderPath(String resourceLoaderPath) {
		this.wac.setServletContext(new MockServletContext());
		this.wac.refresh();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(resourceLoaderPath);
		this.view.setApplicationContext(this.wac);
	}

	private String scriptDirectoryUrl() {
		// Derived from a known resource so that the "file:" URL points at the test
		// resources output directory rather than at the test classes directory.
		String url = getClass().getResource("/org/springframework/web/servlet/view/script/empty.txt").toString();
		return url.substring(0, url.lastIndexOf('/') + 1);
	}

	private interface InvocableScriptEngine extends ScriptEngine, Invocable {
	}

}
