/*
 * Copyright 2002-2016 the original author or authors.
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

package org.springframework.web.reactive.resource;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.springframework.lang.Nullable;
import org.springframework.util.StringUtils;

/**
 * Abstract base class for filename suffix based {@link VersionStrategy}
 * implementations, e.g. "static/myresource-version.js"
 *
 * @author Rossen Stoyanchev
 * @author Brian Clozel
 * @since 5.0
 */
public abstract class AbstractFileNameVersionStrategy implements VersionStrategy {

	protected final Log logger = LogFactory.getLog(getClass());


	@Override
	@Nullable
	public String extractVersion(String requestPath) {
		int fileNameStart = requestPath.lastIndexOf('/') + 1;
		int extensionStart = requestPath.lastIndexOf('.');
		if (extensionStart <= fileNameStart) {
			return null;
		}
		int versionStart = requestPath.lastIndexOf('-', extensionStart) + 1;
		return (versionStart > fileNameStart && versionStart < extensionStart ?
				requestPath.substring(versionStart, extensionStart) : null);
	}

	@Override
	public String removeVersion(String requestPath, String version) {
		String versionString = "-" + version;
		int index = requestPath.lastIndexOf(versionString);
		if (index != -1) {
			return requestPath.substring(0, index) + requestPath.substring(index + versionString.length());
		}
		return requestPath;
	}

	@Override
	public String addVersion(String requestPath, String version) {
		String baseFilename = StringUtils.stripFilenameExtension(requestPath);
		String extension = StringUtils.getFilenameExtension(requestPath);
		return (baseFilename + '-' + version + '.' + extension);
	}

}
