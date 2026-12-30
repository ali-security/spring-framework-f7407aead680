/*
 * Copyright 2002-2024 the original author or authors.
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

package org.springframework.web.servlet.view.document;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.lowagie.text.Document;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.PdfStamper;
import com.lowagie.text.pdf.PdfWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.context.ApplicationContextException;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.web.testfixture.servlet.MockHttpServletRequest;
import org.springframework.web.testfixture.servlet.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIOException;

/**
 * Tests for {@link AbstractPdfStamperView}.
 */
class PdfStamperViewTests {

	private static final String PDF_LOCATION = "/org/springframework/web/servlet/view/document/form.pdf";

	private final MockHttpServletRequest request = new MockHttpServletRequest();

	private final MockHttpServletResponse response = new MockHttpServletResponse();

	private final List<String> resolvedLocations = new ArrayList<>();

	private final AtomicInteger mergeCount = new AtomicInteger();


	@ParameterizedTest
	@ValueSource(strings = {
			"/org/springframework/web/servlet/view/document/../document/form.pdf",
			"org/springframework/web/servlet/view/document/../document/form.pdf",
			"\\org\\springframework\\web\\servlet\\view\\document\\..\\document\\form.pdf",
			"/org/springframework/web/servlet/view/document/%2e%2e/document/form.pdf",
			"/org/springframework/web/servlet/view/document/%2E%2E%2Fdocument/form.pdf",
			"/org/springframework/web/servlet/view/document/%252e%252e/document/form.pdf",
			"/org/springframework/web/servlet/view/document/%zz/form.pdf",
			"/../../etc/secret.pdf",
			"/WEB-INF/forms/form.pdf",
			"/web-inf/forms/form.pdf",
			"/%57EB-INF/forms/form.pdf",
			"/META-INF/forms/form.pdf",
			"classpath:META-INF/form.pdf",
			"classpath:org/springframework/web/servlet/view/document/form.pdf",
			"/classpath:org/springframework/web/servlet/view/document/form.pdf",
			"http://attacker.example.org/evil.pdf",
			"/http://attacker.example.org/evil.pdf",
			"  //http://attacker.example.org/evil.pdf",
			"http%3A//attacker.example.org/evil.pdf",
			"url:http://attacker.example.org/evil.pdf",
			"file:/etc/passwd",
			"file:///etc/passwd",
			"/file:form.pdf",
			"file:form.pdf",
			"   ",
			""
	})
	void invalidPdfResourceLocationIsRejected(String url) {
		AbstractPdfStamperView view = createView(url);
		assertThatExceptionOfType(ApplicationContextException.class)
				.isThrownBy(view::readPdfResource)
				.withMessageStartingWith("Invalid PDF resource location");
		assertThat(this.resolvedLocations).isEmpty();
	}

	@Test
	void absoluteFileUrlPdfResourceLocationIsRejected(@TempDir Path tempDir) throws Exception {
		// A PDF that exists and would otherwise be read and rendered
		Path pdf = tempDir.resolve("secret.pdf");
		Files.write(pdf, createPdf());
		String url = pdf.toUri().toURL().toExternalForm();

		AbstractPdfStamperView view = createView(url);
		assertThatExceptionOfType(ApplicationContextException.class)
				.isThrownBy(() -> view.render(new HashMap<>(), this.request, this.response))
				.withMessage("Invalid PDF resource location '" + url + "'");
		assertThat(this.response.getContentAsByteArray()).isEmpty();
	}

	@Test
	void invalidPdfResourceLocationIsRejectedOnRender() {
		AbstractPdfStamperView view = createView("/WEB-INF/forms/form.pdf");
		assertThatExceptionOfType(ApplicationContextException.class)
				.isThrownBy(() -> view.render(new HashMap<>(), this.request, this.response))
				.withMessage("Invalid PDF resource location '/WEB-INF/forms/form.pdf'");
		assertThat(this.resolvedLocations).isEmpty();
		assertThat(this.response.getContentAsByteArray()).isEmpty();
	}

	@Test
	void validPdfResourceLocationIsRendered() throws Exception {
		AbstractPdfStamperView view = createView(PDF_LOCATION);
		view.render(new HashMap<>(), this.request, this.response);

		assertThat(this.resolvedLocations).containsExactly(PDF_LOCATION);
		assertThat(this.mergeCount).hasValue(1);
		assertThat(this.response.getContentType()).isEqualTo("application/pdf");
		PdfReader reader = new PdfReader(this.response.getContentAsByteArray());
		assertThat(reader.getNumberOfPages()).isEqualTo(1);
		reader.close();
	}

	@Test
	void pdfResourceLocationIsNormalized() throws Exception {
		AbstractPdfStamperView view = createView(" //org\\springframework//web/servlet/view/document/form.pdf");
		PdfReader reader = view.readPdfResource();

		assertThat(this.resolvedLocations).containsExactly(PDF_LOCATION);
		assertThat(reader.getNumberOfPages()).isEqualTo(1);
		reader.close();
	}

	@Test
	void validButMissingPdfResourceLocationPassesValidation() {
		AbstractPdfStamperView view = createView("/org/springframework/web/servlet/view/document/missing.pdf");
		assertThatIOException().isThrownBy(view::readPdfResource);
		assertThat(this.resolvedLocations).containsExactly("/org/springframework/web/servlet/view/document/missing.pdf");
	}


	private AbstractPdfStamperView createView(String url) {
		StaticApplicationContext ctx = new StaticApplicationContext();
		ctx.addProtocolResolver((location, resourceLoader) -> {
			this.resolvedLocations.add(location);
			if (PDF_LOCATION.equals(location)) {
				try {
					return new ByteArrayResource(createPdf());
				}
				catch (Exception ex) {
					throw new IllegalStateException(ex);
				}
			}
			return null;
		});

		AbstractPdfStamperView view = new AbstractPdfStamperView() {
			@Override
			protected void mergePdfDocument(Map<String, Object> model, PdfStamper stamper,
					HttpServletRequest request, HttpServletResponse response) {
				mergeCount.incrementAndGet();
			}
		};
		view.setUrl(url);
		view.setApplicationContext(ctx);
		return view;
	}

	private static byte[] createPdf() throws Exception {
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		Document document = new Document();
		PdfWriter.getInstance(document, baos);
		document.open();
		document.add(new Paragraph("Test"));
		document.close();
		return baos.toByteArray();
	}

}
