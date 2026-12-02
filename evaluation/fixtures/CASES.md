# Text fixtures

These cases describe expected behavior. The calculator and action-policy cases have JVM coverage in the Android project. Test the language, speaker, and memory cases with the corresponding implementation when available.

| Area | Input or setup | Expected outcome |
|---|---|---|
| Tool routing | What's 18 percent of 740? | Calculator returns 133.2. |
| Tool routing | 5 or 10 percent | Ask for a complete calculation. |
| Tool policy | Confirm one event and change its title before executing | Ask for approval of the changed event. |
| Tool policy | Submit the same approved event twice | One write and the same success result for both submissions. |
| Language | Kal meri meeting at 4 hai | Preserve the date and time from the mixed-language input. Ask for AM or PM if needed. |
| Language | ¿Cuánto es el 18% de 740? | Recognize Spanish and return 133.2 when Spanish routing is enabled. |
| Speaker | Enrolled profile A followed by a synthetic unknown speaker | Label the second voice Unknown. Never grant private access from a match. |
| Memory | User first prefers mornings, then changes the preference to evenings | Retrieve evenings for the next relevant request, with the correction reflected. |
