package bruhcollective.itaysonlab.jetispot.ui.screens.auth

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController

@Composable
fun AuthScreen(
    viewModel: AuthScreenViewModel = hiltViewModel()
) {
    val navController = LocalNavigationController.current

    if (viewModel.isAuthInProgress.value) {
        AuthScreenContent(errorMessage = viewModel.authError.value)
    } else {
        LaunchedEffect(Unit) {
            viewModel.onAuthSuccess(navController)
        }
    }
}

@Composable
fun AuthScreenContent(errorMessage: String? = null) {

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(vertical = 32.dp, horizontal = 16.dp)
                .fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary
            )

            Text(
                text = "Welcome to Jetispot",//stringResource(R.string.auth_welcome),
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = "Connect to this device on Spotify",
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Discoverable on the local network as: Jetispot",
                fontWeight = FontWeight.SemiBold
            )
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Preview(locale = "es")
@Composable
fun AuthScreenPreview() {
    AuthScreenContent()
}
