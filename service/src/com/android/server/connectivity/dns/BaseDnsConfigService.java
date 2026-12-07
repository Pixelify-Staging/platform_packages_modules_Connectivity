/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.connectivity.dns;

import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_ADGUARD;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_APPLIEDPRIVACY;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_CIRA;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_CLEANBROWSING;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_CLOUDFLARE;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_CZNIC;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_GOOGLE;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_MULLVAD;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_OFF;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_PROVIDER_HOSTNAME;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_QUADNINE;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_RESTENA;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_SWITCH;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_TWNIC;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_MODE_UNCENSOREDDNS;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_ADGUARD;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_APPLIEDPRIVACY;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_CIRA;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_CLEANBROWSING;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_CLOUDFLARE;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_CZNIC;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_GOOGLE;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_MULLVAD;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_QUADNINE;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_RESTENA;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_SWITCH;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_TWNIC;
import static android.net.ConnectivitySettingsManager.PRIVATE_DNS_SPECIFIER_UNCENSOREDDNS;

import android.annotation.NonNull;
import android.annotation.RequiresNoPermission;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivitySettingsManager;
import android.net.IDnsResolver;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.resolv.unstable.IDnsResolverUnstable;
import android.net.resolv.unstable.IDnsResolverUnstableCallback;
import android.net.shared.PrivateDnsConfig;
import android.os.RemoteException;
import android.provider.Settings;

/**
 * Base interface for DNS configuration service. Allows swapping between legacy DnsManager and new
 * DnsConfigService.
 *
 * @hide
 */
public abstract class BaseDnsConfigService {
    public static final String DOH_LIB_NAME = "libresolvrs_doh_ffi.so";
    public static final String DOH_LIB_Q24_NAME = "libresolvrs_doh_ffi_q24.so";

    protected final Context mContext;
    protected IDnsResolverUnstable mUnstableService;

    protected BaseDnsConfigService(Context context) {
        mContext = context;
    }

    /** Initialize the state of the IDnsResolverUnstable service. */
    public void initializeDnsResolverUnstable(@NonNull final IDnsResolver dnsResolver,
            @NonNull final String dohLibName, boolean useNewDnsProxy) {
        final IDnsResolverUnstableCallback callback = new IDnsResolverUnstableCallback.Stub() {
            @Override
            @RequiresNoPermission
            public boolean checkPermission(String permission, int pid, int uid) {
                return mContext.checkPermission(permission, pid, uid)
                        == PackageManager.PERMISSION_GRANTED;
            }
        };
        try {
            mUnstableService =
                    IDnsResolverUnstable.Stub.asInterface(dnsResolver.getUnstableInterface());
            mUnstableService.initialize(callback, dohLibName, useNewDnsProxy);
        } catch (RemoteException e) {
            throw new IllegalStateException("Failed to initialize IDnsResolverUnstable", e);
        }
    }

    /** Called when a network is removed from the system. */
    public abstract void removeNetwork(@NonNull Network network);

    /** Called when capabilities of a network change. */
    public abstract void onCapabilitiesChanged(int netId, @NonNull NetworkCapabilities nc);

    /** Called when LinkProperties of a network change. */
    public abstract void onLinkPropertiesChanged(int netId, @NonNull LinkProperties lp);

    /**
     * Updates the given LinkProperties with the private DNS status applicable to the specified UID.
     */
    public abstract void updatePrivateDnsStatus(int netId, @NonNull LinkProperties lp, int uid);

    /** Forces a restart of the private DNS validation for the given network. */
    public abstract void forceRestartPrivateDnsValidation(int netId);

    /** Get the active device-wide PrivateDnsConfig on the given network. */
    @NonNull
    public abstract PrivateDnsConfig getPrivateDnsConfig(@NonNull Network network);

    /** Read the device-wide PrivateDnsConfig from settings. */
    @NonNull
    public PrivateDnsConfig getPrivateDnsConfig() {
        return getPrivateDnsConfig(mContext);
    }

    /** Read the device-wide PrivateDnsConfig from settings. */
    public static PrivateDnsConfig getPrivateDnsConfig(Context context) {
        final int mode = ConnectivitySettingsManager.getPrivateDnsMode(context);

        return switch (mode) {
            case PRIVATE_DNS_MODE_PROVIDER_HOSTNAME -> {
                final String specifier =
                        getStringSetting(context.getContentResolver(), PRIVATE_DNS_SPECIFIER);
                yield new PrivateDnsConfig(specifier, null);
            }
            case PRIVATE_DNS_MODE_ADGUARD ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_ADGUARD, null);
            case PRIVATE_DNS_MODE_APPLIEDPRIVACY ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_APPLIEDPRIVACY, null);
            case PRIVATE_DNS_MODE_CLEANBROWSING ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_CLEANBROWSING, null);
            case PRIVATE_DNS_MODE_CIRA ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_CIRA, null);
            case PRIVATE_DNS_MODE_CZNIC ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_CZNIC, null);
            case PRIVATE_DNS_MODE_CLOUDFLARE ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_CLOUDFLARE, null);
            case PRIVATE_DNS_MODE_GOOGLE ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_GOOGLE, null);
            case PRIVATE_DNS_MODE_MULLVAD ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_MULLVAD, null);
            case PRIVATE_DNS_MODE_QUADNINE ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_QUADNINE, null);
            case PRIVATE_DNS_MODE_RESTENA ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_RESTENA, null);
            case PRIVATE_DNS_MODE_SWITCH ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_SWITCH, null);
            case PRIVATE_DNS_MODE_TWNIC ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_TWNIC, null);
            case PRIVATE_DNS_MODE_UNCENSOREDDNS ->
                    new PrivateDnsConfig(PRIVATE_DNS_SPECIFIER_UNCENSOREDDNS, null);
            default -> new PrivateDnsConfig(mode != PRIVATE_DNS_MODE_OFF);
        };
    }

    private static String getStringSetting(ContentResolver cr, String which) {
        return Settings.Global.getString(cr, which);
    }
}
