/*
 * Copyright (C) 2026 Nekono Nana KAKKO KARI
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.openintents.ssh.authentication.response;

import android.app.PendingIntent;
import android.content.Intent;
import org.openintents.ssh.authentication.SshAuthenticationApi;
import org.openintents.ssh.authentication.SshAuthenticationApiError;

public class AuthKeysResponse extends Response {

    private String[] mKeyIds;
    private String[] mKeyDescriptions;
    private String[] mKeyTokenSerials;

    public AuthKeysResponse(Intent data) {
        super(data);
    }

    public AuthKeysResponse(PendingIntent pendingIntent) {
        super(pendingIntent);
    }

    public AuthKeysResponse(SshAuthenticationApiError error) {
        super(error);
    }

    public AuthKeysResponse(String[] keyIds, String[] keyDescriptions) {
        this(keyIds, keyDescriptions, null);
    }

    public AuthKeysResponse(String[] keyIds, String[] keyDescriptions, String[] keyTokenSerials) {
        super();
        mKeyIds = keyIds;
        mKeyDescriptions = keyDescriptions;
        mKeyTokenSerials = keyTokenSerials;
    }

    @Override
    protected void getResults(Intent intent) {
        mKeyIds = intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_IDS);
        mKeyDescriptions = intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_DESCRIPTIONS);
        mKeyTokenSerials = intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_TOKEN_SERIALS);
    }

    @Override
    protected void putResults(Intent intent) {
        intent.putExtra(SshAuthenticationApi.EXTRA_KEY_IDS, mKeyIds);
        intent.putExtra(SshAuthenticationApi.EXTRA_KEY_DESCRIPTIONS, mKeyDescriptions);
        intent.putExtra(SshAuthenticationApi.EXTRA_KEY_TOKEN_SERIALS, mKeyTokenSerials);
    }

    public String[] getKeyIds() {
        return mKeyIds;
    }

    public String[] getKeyDescriptions() {
        return mKeyDescriptions;
    }

    public String[] getKeyTokenSerials() {
        return mKeyTokenSerials;
    }
}
