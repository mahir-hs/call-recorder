package dev.opencallrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.opencallrecorder.R
import dev.opencallrecorder.data.CallInfo
import dev.opencallrecorder.data.Person
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PeopleScreen(initial: List<Person>, onChange: (List<Person>) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf(initial) }
    val people by produceState<List<Person>?>(null) {
        val contacts = withContext(Dispatchers.IO) { CallInfo.people(context) }
        // Someone's number may have changed since they were chosen. People no longer in the contacts stay listed.
        chosen = chosen.map { old -> contacts.firstOrNull { it.name == old.name } ?: old }
        onChange(chosen)
        value = chosen.filter { old -> contacts.none { it.name == old.name } } + contacts
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.choose_people), onBack)
        Column(Modifier.fillMaxSize()) {
            val all = people ?: return@Column
            if (all.isEmpty()) {
                Text(stringResource(R.string.no_contacts), Modifier.padding(Edge), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            SearchField(query, hint = R.string.search_people) { query = it }
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 24.dp)) {
                items(all.filter { it.name.contains(query.trim(), ignoreCase = true) }, key = { it.name }) { person ->
                    PersonRow(person, chosen.any { it.name == person.name }) { on ->
                        chosen = if (on) chosen + person else chosen.filterNot { it.name == person.name }
                        onChange(chosen)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(person: Person, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth()
        .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
        .padding(horizontal = Edge, vertical = 11.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Avatar(person.name, size = 44.dp)
    Column(Modifier.weight(1f)) {
        Text(person.name, style = MaterialTheme.typography.bodyLarge)
        Text(
            person.numbers.first(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Checkbox(checked, onCheckedChange = null)
}
