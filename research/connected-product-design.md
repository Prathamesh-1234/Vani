# Vani connected assistant

**Product design · December 3, 2026 · Galaxy M35 pilot**

Vani should answer the next practical question and hand off the next action with as little friction as possible. Prioritize the questions people ask while getting ready, commuting, running errands, or planning something with someone else. Preserve offline answers, deterministic tools, and the master pause control.

**Pilot scope.** Deliver live weather for a named place and supervised handoffs for public search and Maps. Verify the actions on the M35 and retain browser fallback. The existing authenticated web search, Places and Routes gateway is the starting point for a richer in-app release after Android sign-in, provider credentials, terms and live validation are complete. The acceptance table describes intended behavior. The build verification records actual results.

## Everyday jobs

| When | Example request | What Vani should do | Scope |
| --- | --- | --- | --- |
| Getting ready | “What’s the weather in Pune today?” | Ask permission for the lookup, disambiguate the city when needed, then show and optionally read the provider forecast with date and source. | Pilot in-app |
| Choosing when to leave | “Directions to Pune Junction” | Preview the destination and open Maps after review. The destination app can use its own location settings. | Pilot handoff |
| Running an errand | “Find vegetarian restaurants in Baner” | Preview the search text, then open a Maps results list. The user chooses the result. | Pilot handoff |
| Checking something current | “Search the web for the latest Pune Metro timetable” | Preview the search text and open the browser. The browser handles source browsing. | Pilot handoff |
| Checking a schedule or status | “Is flight AI 851 on time?” or “Check my train status” | Ask for a missing travel date or identifier, then offer a public search or official carrier handoff. Offer in-app status only after integrating an approved provider. | Browser now, typed provider later |
| Finding what’s open | “Which chemists in Kothrud are open now?” | A Places integration can show place name, locality, source and opening status where available. Show unknown status explicitly. Hand off to Maps for details. | Authenticated Places phase |
| Planning a route | “How long from Viman Nagar to Hinjawadi by car?” | Confirm endpoints and mode. Return provider ETA, distance, retrieval time and Maps link. Clearly label estimated arrival. | Authenticated Routes phase |
| Catching up | “What changed in the metro schedule this week?” | Retrieve fresh public source cards, prioritize the transport operator or other authoritative sources, and cite any summary. Offer the browser whenever sources are weak. | Authenticated search phase |
| Communicating | “Draft a message saying I’ll be 15 minutes late” | Compose locally and review the recipient and text. Open the SMS composer or Android Sharesheet. The user chooses the destination and sends. | Existing SMS review, Sharesheet extension |
| Planning with people | “What’s on my calendar today?” or “Draft a meeting Friday at 4” | Read the Android Calendar provider with permission or preview an editable event. Hand off to Calendar to save it and let Calendar manage synchronization. | Existing controlled Android tools |
| Finding personal items | “Find the ticket in my email” or “Summarize this document” | Prefer a user-selected document, share or paste. Account reads need explicit account authorization and separate scope. Return minimal excerpts and retain data only when the user asks. | Selected-content phase, account connectors later |
| Shopping and services | “Compare prices for this model” or “Open a cab to the station” | Use public sources for comparison and supported links for handoff. Let the provider show current price and handle any booking, checkout or payment. | Public search or supported handoff |
| Learning and media | “Show a tutorial for changing a tyre” | Open approved search results or a user-selected media app. A media service API can be evaluated separately if users need playback control. | Browser or approved app handoff |

## Android integration contract

1. **Choose a capability.** Keep the app-action registry finite and versioned. Each entry defines allowed input fields, validators, review copy, resolver, OS permission, data category and fallback. The local router proposes known actions. Gemma can propose actions through its existing reviewed channel. Execution uses typed actions mapped to code-owned adapters. [Android common intents](https://developer.android.com/guide/components/intents-common)
2. **Choose a destination app where the action supports it.** Start with system resolution for viewing approved links, Android Calendar editor, dialer, Contacts picker and the Sharesheet. Use documented partner links for named integrations. If named-app preferences are added, let the user choose among applications discovered for that specific intent and verify the choice each time. Use narrow package visibility if querying handlers is necessary. Handle missing, disabled and blocked apps through a safe fallback. [Send the user to another app](https://developer.android.com/training/basics/intents/sending) · [Android package visibility](https://developer.android.com/training/package-visibility) · [Android Sharesheet](https://developer.android.com/training/sharing/send)
3. **Separate handoff from app-account access.** A browser, Maps or message view can open with a reviewed payload. Reading private mail, cloud files, order history or a private calendar requires a supported provider API and scoped user approval. Obtain account authorization separately from sign-in, request the minimum scope at the moment of use, and provide a disconnect control. Use Android document selection for a single user-selected file. [Android authorization](https://developer.android.com/identity/authorization) · [Android common intents](https://developer.android.com/guide/components/intents-common)
4. **Keep the user in control of mutations.** Present exact recipients, content, amounts and destinations. Final sending, dialing, purchasing and payment are actions completed in the recipient app. Vani rejects arbitrary intent URIs, arbitrary app components and accessibility-based screen automation. The master switch blocks new Vani actions and invalidates pending reviews. The receiving app retains control over actions it already received. [Android intents and intent filters](https://developer.android.com/guide/components/intents-filters)
5. **Minimize location access.** The pilot uses a named city, locality or origin supplied by the user. Maps can request its own permissions after handoff. If in-app “near me” becomes necessary, introduce a one-shot foreground permission with approximate location support, an explicit location indicator, and a typed-place fallback. Keep location history out of the initial product. [Android location permissions](https://developer.android.com/training/location/permissions)

## Interaction and information architecture

| State | Phone | Headset |
| --- | --- | --- |
| Ready | Chat, starter tasks, Setup & tools, master switch | Ask by voice with the selected microphone |
| Decision | Local tools answer immediately. For live queries, a short prompt shows the proposed lookup or handoff. | Speak a short clarification or ask the user to review the displayed action. Keep sensitive payloads off the speaker. |
| Review | Display capability, recipient provider/app, exact query or location, and Continue and Cancel. The master switch remains available or is represented by Pause in a review. | No provider call until approval. A safe first pilot can require phone confirmation. |
| Fetching | Show named provider and cancel affordance. Leave typing and the review context legible. | Retain stop and route-loss behavior. Avoid speaking placeholder results. |
| Result | One-line answer, useful details, dated source, and links to open in Maps/browser. Identify forecast location and date, and show when Vani retrieved it. | Read the useful short answer if the turn was requested by voice. User can still inspect source and details later. |
| Fallback | Explain the failure and offer explicit browser or Maps handoff. Keep the draft when useful. | Announce brief failure and point to the phone control. |
| Paused | Block new work and discard stale callbacks and offers. | Stop active capture and playback using the existing session controls. |

For ambiguous weather cities, ask for a state or country or offer a location selector. Distinguish forecast and observation, use dates in the requested location’s time zone, and preserve units. For unavailable results, give source and retry context or offer an explicit fallback. Weather estimates support daily planning. Official warning services remain the reference for severe alerts. [Open-Meteo geocoding](https://open-meteo.com/en/docs/geocoding-api) · [Open-Meteo forecast](https://open-meteo.com/en/docs)

## Technical architecture and provider choices

```text
Voice or typed request
  -> Android transcript or text
  -> deterministic tools and bounded intent router
  -> typed proposal with missing-field detection
      -> local handler
      -> reviewed app handoff
      -> consented public provider adapter
      -> consented authenticated gateway
  -> validated result and source
  -> screen, optional speech, and reviewed next action
```

| Area | Decision |
| --- | --- |
| Public weather pilot | Use a fixed HTTPS geocoding and weather adapter with explicit named-place review. Request only required variables and days. Validate response shape, bound request and result sizes, and attach attribution. Open-Meteo’s free endpoint is intended for non-commercial use with attribution and provider rate limits. A commercial rollout needs a paid or separately approved provider. [Provider terms](https://open-meteo.com/en/terms) |
| Keyless nearby search and directions | Use documented Google Maps URLs with encoded parameters and `api=1`; the app or browser opens according to Android’s link handling. Keep APIs for in-app place data and ETA separate. [Maps URLs](https://developers.google.com/maps/documentation/urls/get-started) |
| Sourced public search | Extend the existing Node gateway and its typed `/v1/search` endpoint. Keep Brave credentials server-side. Render bounded result cards with clickable source URLs. Add Gemma summarization after citation and untrusted-content tests. Confirm plan terms for programmatic reuse of retrieved content. [Brave Web Search API](https://api-dashboard.search.brave.com/documentation/services/web-search) |
| In-app Places and Routes | Use the existing gateway adapters and minimal Google field masks. Budget for provider billing, restriction, attribution and regional availability. Show fetched facts and estimates with source and retrieval time. [Places Text Search](https://developers.google.com/maps/documentation/places/web-service/text-search) · [Compute Routes](https://developers.google.com/maps/documentation/routes/compute_route_directions) |
| Identity, networking and storage | Use Android sign-in and short-lived, scoped gateway access tokens in the authenticated phase. Keep provider secrets and token exchange on appropriate trusted components. The gateway already checks signed RS256 JWTs, issuer, audience, expiry and `vani.tools` scope. For a multi-instance deployment add shared quotas and HTTPS ingress. Keep Android Room for explicitly saved personal items. Keep pilot provider responses transient. |

Give each operation a request identifier and invalidate it when master pause, cancellation, activity stop, or a newer request occurs. Fixed egress hosts, HTTPS, URL encoding, host checks, bounded payloads and connection/read deadlines reduce accidental data exposure. Keep logs to route type, duration, outcome and build metadata. Keep transcripts, locations, contact details, tokens and result text out of operational logs. Strip or present server content as data. Provider text may suggest information for the user but cannot create a tool command or change routing. Retry only safe reads within the remaining latency budget. Offer an explicit external fallback with its own data review.

## Delivery and acceptance

| Stage | Exit criteria |
| --- | --- |
| 0 · Baseline | Existing offline arithmetic and Gemma answers still run. Master Off blocks new connected work. Test fixtures record route success, timings, and confirmed launches. |
| 1 · Useful internet pilot | Weather by explicit city with provider attribution and cancellation. Reviewed Maps search, directions and browser flows. Verify missing apps, offline operation, ambiguous location, failed lookups, and pause while a lookup is outstanding. |
| 2 · Authenticated results | Android sign-in, provider configuration and a real authenticated deployment. Web results, Places cards and ETAs tested with realistic examples and provider contract cases. Verify signed token rejection, quotas, revocation, no credentials in APK, and no persisted raw query logs. |
| 3 · User-selected content | Review and pass data through Android pickers or sharing. Pilot at most one scoped account connector after evidence of recurring demand. Verify scope, account switching, deletion, cancellation, and permission denial. |
| 4 · Release | Commercial provider terms approved, confirmed app and locale matrix, accessibility and real earbud acceptance, staged rollout with kill switches, budget alerts, support expectations, and rollback to offline+handoff. |

Proposed gates include zero requests on deny or cancel, zero late results after master pause, zero unauthorized mutations, and source and freshness labels for every in-app live result. Target at least 95% correct route on an agreed pilot corpus and report clarification and fallback separately. Set a provisional target of p95 under 5 seconds from explicit consent to a usable connected read on representative Wi-Fi and mobile data. Record routing, provider and output stages independently. Track task completion, fallback rate, latency, and stale-result incidents using fixtures or opt-in pilot telemetry with no raw queries.

Minimum matrix covers the 6 GB Galaxy M35 and another Android version before broader rollout. Include Wi-Fi, mobile data, airplane mode, captive portal, DNS failure, timeout, provider 429/5xx, malformed JSON, duplicate results, unsupported cities, both city and daily date ambiguity, missing destination app, locked screen, denied permissions, new request during fetch, and device route loss. Use provider fixture data for determinism, at least one separately consented live smoke per enabled provider, and a real Oppo/TWS run before promising hands-free completion. Record pass, fail, or blocked with build and provider details. Avoid sending real contacts, addresses or account data in automated testing.

## Decisions to close before expansion

Confirm whether the project is eligible for the non-commercial weather endpoint and what monthly traffic and budget apply. Select an identity provider and approved live search/Places/Routes contracts before activating authenticated workflows. Pick pilot languages, public-source and city accuracy expectations, app handoff priorities, and consent wording. Add personal account connectors after the pilot shows a repeated task that justifies separate authorization.

## Pilot implementation and verification record

- Chat and the foreground headset screen share a connected request panel. The current-weather and today's outlook card asks permission before the city leaves the phone and offers a selection when place names are ambiguous. The result shows attribution and the provider's model time. No device-location permission is requested.
- Connected app switches govern Browser, Google Maps, YouTube, and Google Play Store. Maps and Browser keep their existing default availability. YouTube and Play Store require opt-in. App-specific links are package-scoped, and browser fallback requires Browser to be enabled.
- The free Open-Meteo path is available only in the debug pilot build. A commercial release needs an approved provider arrangement. The authenticated gateway and private account integrations remain separate rollout work.
- The debug and instrumentation APKs built. All 45 Android unit tests, 11 M35 instrumentation tests, and 5 gateway loopback tests passed. Android Lint reported zero errors and 10 warnings. On the M35, Vani asked for approval, let the tester choose Pune, Maharashtra, India, and displayed a live Open-Meteo forecast with its model time and attribution. A reviewed pharmacy search opened Google Maps. The OS resolved the YouTube and Play Store handlers, and instrumentation verified the disabled-app guard. No signed-in provider or earbud network session was exercised.

### Search handoff follow-up

The first M35 pharmacy check established that Maps opened. It did not verify the query or inspect business results. The follow-up uses Android's [native Maps search intent](https://developer.android.com/guide/components/google-maps-intents#search-for-a-location), retains the complete reviewed query after returning, and offers an explicit browser retry where permission allows. The [external search verification checklist](../evaluation/device-benchmarks/PROTOCOL.md#verify-external-search-results) now requires the receiving screen to show the intended result. Vani does not claim that an external service found a result when the intent was merely accepted.

#### Galaxy M35 result check, December 4, 2026

The installed APK matched the Maps fix. From a fresh Maps launch, the exact Vani request “Find pharmacies near Kothrud” produced visible Maps listings for Green Pharmacy and Apollo Pharmacy Kothrud Pune. The accessibility dump exposed the search term but omitted the visible business cards, so the final screen was inspected directly. The previous HTTPS build also showed listings in a separate run, so a permanent failure of the old link was not reproduced.

Android Back retained the Kothrud review. The device's Browser permission was off, so its retry remained hidden in that manual check. The permission-enabled retry and lifecycle behavior passed in the Connected Assistant instrumentation suite without changing the user's final settings. In total, 46 unit tests and 8 targeted M35 tests passed. Android Lint reported zero errors and 11 warnings. The results were displayed in Maps.
